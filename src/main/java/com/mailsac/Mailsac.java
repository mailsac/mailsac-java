package com.mailsac;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Receive and check emails in your tests. One client serves all tests, also at the same time.
 *
 * <pre>{@code
 * Mailsac mailsac = new Mailsac(); // reads the key from MAILSAC_KEY
 * String address = mailsac.newAddress("signup");
 * Message email = mailsac.waitForEmail(address, new Search().subject("Confirm"));
 * }</pre>
 */
public final class Mailsac {
    static final String VERSION = "1.0.0";

    private static final String KEYS = "https://mailsac.com/v2/credentials/keys";
    private static final Pattern SAVED_ID = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    private static final double SECOND = 1e9;
    /** One call waits at most this many seconds on the server. Longer waits are several calls. */
    private static final int LONGEST_CALL = 50;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private final String key;
    private final String base;

    /** A client with the API key in the environment variable MAILSAC_KEY. */
    public Mailsac() {
        this(null);
    }

    /**
     * A client with this API key.
     *
     * @param apiKey make one at <a href="https://mailsac.com/v2/credentials/keys">mailsac.com</a>
     */
    public Mailsac(String apiKey) {
        this(apiKey, "https://mailsac.com/api");
    }

    /**
     * A client for another address of the API.
     *
     * @param apiKey the API key, or null to read it from MAILSAC_KEY
     * @param baseUrl for example {@code https://mailsac.com/api}
     */
    public Mailsac(String apiKey, String baseUrl) {
        key = firstKey(apiKey, System.getenv("MAILSAC_KEY"));
        base = baseUrl.replaceAll("/+$", "");
    }

    static String firstKey(String... keys) {
        for (String key : keys) {
            if (key != null && !key.isBlank()) {
                return key.trim();
            }
        }
        throw new IllegalArgumentException("Pass an API key or set MAILSAC_KEY. Make one at " + KEYS);
    }

    /**
     * An address at mailsac.com that nobody used before. Mail to mailsac.com is public.
     *
     * @return the address
     */
    public String newAddress() {
        return newAddress("test");
    }

    /**
     * An address at mailsac.com that nobody used before. Mail to mailsac.com is public.
     *
     * @param prefix how the address starts, for example "signup"
     * @return the address
     */
    public String newAddress(String prefix) {
        return newAddress(prefix, "mailsac.com");
    }

    /**
     * An address that nobody used before, at a domain of yours. Its mail is private.
     *
     * @param prefix how the address starts, for example "signup"
     * @param domain your own domain or a name like {@code yourteam.msdc.co}
     * @return the address
     */
    public String newAddress(String prefix, String domain) {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return (prefix + "-" + unique + "@" + domain).toLowerCase(Locale.ROOT);
    }

    /**
     * Waits up to 60 seconds for an email and returns the newest, as soon as there is one.
     *
     * @param address where the email arrives
     * @return the email with its text, links and codes
     * @throws NoEmailException when none arrived in time
     */
    public Message waitForEmail(String address) {
        return waitForEmail(address, new Search());
    }

    /**
     * Waits for an email that fits and returns the newest, as soon as there is one.
     *
     * @param address where the email arrives
     * @param search which email, and how long to wait
     * @return the email with its text, links and codes
     * @throws NoEmailException when none arrived in time
     */
    public Message waitForEmail(String address, Search search) {
        long end = System.nanoTime() + search.timeout.toNanos();
        while (true) {
            long seconds = Math.min(LONGEST_CALL, Math.max(1, Math.round((end - System.nanoTime()) / SECOND)));
            StringBuilder query = new StringBuilder("?timeout=").append(seconds);
            search.query.forEach((name, value) -> query.append('&').append(name).append('=').append(encode(value)));
            try {
                return new Message(Json.object(json("GET", messages(address) + "/wait" + query, null, seconds + 15)));
            } catch (MailsacException e) {
                // no answer or a server that is restarting: try again while there is time
                boolean shortOutage = e.getCause() instanceof IOException || e.status() >= 502 && e.status() <= 504;
                if (!shortOutage && (e.status() != 404 || !e.getMessage().contains("No matching email"))) {
                    throw e;
                }
                if (shortOutage) {
                    if (end - System.nanoTime() < 2 * SECOND) {
                        throw e;
                    }
                    pause();
                }
            }
            if (end - System.nanoTime() < SECOND) {
                StringBuilder wanted = new StringBuilder();
                search.query.forEach((name, value) ->
                        wanted.append(", ").append(name).append(" '").append(value).append('\''));
                String waited = String.valueOf(search.timeout.toMillis() / 1000.0).replaceAll("\\.0$", "");
                throw new NoEmailException("No email reached " + address + " within " + waited + " seconds" + wanted);
            }
        }
    }

    /**
     * The emails of an address, the newest first, without their text.
     *
     * @param address the address
     * @return the emails
     */
    public List<Message> list(String address) {
        return emails(messages(address));
    }

    /**
     * The newest emails of an address, the newest first, without their text.
     *
     * @param address the address
     * @param limit how many at most
     * @return the emails
     */
    public List<Message> list(String address, int limit) {
        return emails(messages(address) + "?limit=" + limit);
    }

    /**
     * The email as plain text.
     *
     * @param email the email
     * @return the text
     */
    public String text(Message email) {
        return new String(content("text", email), StandardCharsets.UTF_8);
    }

    /**
     * The HTML of the email as it was sent, with its scripts and pictures.
     *
     * @param email the email
     * @return the HTML
     */
    public String html(Message email) {
        return new String(content("dirty", email), StandardCharsets.UTF_8);
    }

    /**
     * The whole email as it was received, headers and attachments included.
     *
     * @param email the email
     * @return the bytes
     */
    public byte[] raw(Message email) {
        return content("raw", email);
    }

    /**
     * Deletes the email.
     *
     * @param email the email
     */
    public void delete(Message email) {
        call("DELETE", messages(email.address()) + "/" + encode(email.id()), null, 30);
    }

    /**
     * The code an authenticator app shows now.
     *
     * @param key the key your app shows beside the QR code, the {@code otpauth://} link inside the QR code, or the ID
     *     of an authenticator you saved at mailsac.com
     * @return the code
     */
    public String authenticatorCode(String key) {
        Object answer = SAVED_ID.matcher(key).matches()
                ? json("GET", "/authenticators/" + key + "/code", null, 30)
                : json("POST", "/authenticators/code", "{\"key\":" + Json.quote(key) + "}", 30);
        return String.valueOf(Json.object(answer).get("code"));
    }

    /**
     * Finds what breaks in email apps, broken links and images, and template fields that weren't filled in.
     *
     * @param html the HTML of the email
     * @return what to fix
     */
    public HtmlCheck checkHtml(String html) {
        return checkHtml(html, null, false);
    }

    /**
     * Finds what breaks in email apps, broken links and images, and template fields that weren't filled in.
     *
     * @param html the HTML of the email
     * @param subject the subject of the email, or null
     * @return what to fix
     */
    public HtmlCheck checkHtml(String html, String subject) {
        return checkHtml(html, subject, false);
    }

    /**
     * Finds what breaks in email apps, and broken links and images.
     *
     * @param html the HTML of the email
     * @param subject the subject of the email, or null
     * @param template true when the HTML still has its fields, such as {@code {{first_name}}}
     * @return what to fix
     */
    public HtmlCheck checkHtml(String html, String subject, boolean template) {
        String body = "{\"html\":" + Json.quote(html) + (subject == null ? "" : ",\"subject\":" + Json.quote(subject))
                + ",\"template\":" + template + "}";
        return new HtmlCheck(Json.object(json("POST", "/email-checks", body, 60)));
    }

    private List<Message> emails(String path) {
        List<Message> emails = new ArrayList<>();
        for (Object email : Json.list(json("GET", path, null, 30))) {
            emails.add(new Message(Json.object(email)));
        }
        return Collections.unmodifiableList(emails);
    }

    private static String messages(String address) {
        return "/addresses/" + encode(address) + "/messages";
    }

    private byte[] content(String kind, Message email) {
        return call("GET", "/" + kind + "/" + encode(email.address()) + "/" + encode(email.id()), null, 30);
    }

    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20").replace("%40", "@");
    }

    private static void pause() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
    }

    private static MailsacException interrupted(InterruptedException e) {
        Thread.currentThread().interrupt();
        return new MailsacException("Interrupted while waiting for the API", 0, e);
    }

    private Object json(String method, String path, String body, long seconds) {
        String answer = new String(call(method, path, body, seconds), StandardCharsets.UTF_8);
        try {
            return Json.parse(answer);
        } catch (IllegalArgumentException e) {
            throw new MailsacException("The answer of " + base + " is not JSON: " + start(answer), 200, e);
        }
    }

    private byte[] call(String method, String path, String body, long seconds) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .timeout(Duration.ofSeconds(seconds))
                .header("Mailsac-Key", key)
                .header("Accept", "*/*")
                .header("User-Agent", "mailsac-java/" + VERSION);
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        HttpResponse<byte[]> answer;
        try {
            answer = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            throw new MailsacException("No connection to " + base + ": " + reason, 0, e);
        } catch (InterruptedException e) {
            throw interrupted(e);
        }
        if (answer.statusCode() >= 300) {
            throw new MailsacException(answer.statusCode() + ": " + problem(answer.body()), answer.statusCode(), null);
        }
        return answer.body();
    }

    /** What the API says went wrong. */
    private static String problem(byte[] body) {
        String answer = new String(body, StandardCharsets.UTF_8);
        try {
            Map<String, Object> fields = Json.object(Json.parse(answer));
            return fields.containsKey("message") ? String.valueOf(fields.get("message")) : start(answer);
        } catch (IllegalArgumentException e) {
            return start(answer);
        }
    }

    private static String start(String answer) {
        return answer.substring(0, Math.min(200, answer.length()));
    }
}
