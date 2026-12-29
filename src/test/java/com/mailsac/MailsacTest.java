package com.mailsac;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MailsacTest {
    private static final String LISTED = "{\"_id\":\"abc-0\",\"inbox\":\"a@mailsac.com\",\"subject\":\"Your code\","
            + "\"received\":\"2027-01-31T09:30:00.123Z\",\"from\":[{\"address\":\"shop@example.com\",\"name\":\"Shop\"}],"
            + "\"links\":[\"https://example.com/c?t=1\"],\"size\":2143,\"read\":false,\"savedBy\":null}";
    private static final String EMAIL =
            LISTED.replaceFirst("}$", ",\"text\":\"Your code is 482913\",\"codes\":[\"482913\"]}");
    private static final String NOTHING =
            "{\"message\":\"No matching email reached a@mailsac.com within 1 seconds. Call again to keep waiting.\"}";

    private FakeServer server;
    private Mailsac mailsac;

    @BeforeEach
    void start() throws IOException {
        server = new FakeServer();
        mailsac = server.client();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private List<String> asked() {
        return server.calls.stream().map(call -> call.asked).collect(Collectors.toList());
    }

    @Test
    void waitReturnsTheEmail() {
        server.answer(200, EMAIL);
        Message email = mailsac.waitForEmail("a@mailsac.com", new Search().subject("code").sender("shop@"));
        assertEquals("abc-0", email.id());
        assertEquals("a@mailsac.com", email.address());
        assertEquals("Your code", email.subject());
        assertEquals("shop@example.com", email.sender());
        assertEquals("482913", email.code());
        assertEquals(List.of("https://example.com/c?t=1"), email.links());
        assertEquals("Your code is 482913", email.text());
        assertEquals(Instant.parse("2027-01-31T09:30:00.123Z"), email.received());
        assertEquals(2143L, email.fields().get("size"));
        assertEquals("Message[Your code, from shop@example.com, to a@mailsac.com]", email.toString());
        assertEquals(List.of("GET /api/addresses/a@mailsac.com/messages/wait"), asked());
        assertEquals("timeout=50&subject=code&from=shop@", server.calls.get(0).query);
        assertEquals("secret-key", server.calls.get(0).headers.getFirst("Mailsac-Key"));
        assertEquals("mailsac-java/1.0.0", server.calls.get(0).headers.getFirst("User-Agent"));
    }

    @Test
    void waitAsksAgainUntilTheTimeIsOver() {
        for (int i = 0; i < 4; i++) {
            server.answer(404, NOTHING);
        }
        NoEmailException e = assertThrows(NoEmailException.class, () -> mailsac.waitForEmail(
                "a@mailsac.com", new Search().subject("x").timeout(Duration.ofSeconds(1))));
        assertEquals("No email reached a@mailsac.com within 1 seconds, subject 'x'", e.getMessage());
        assertEquals(404, e.status());
    }

    @Test
    void aLongWaitIsSeveralCalls() {
        server.answer(404, NOTHING).answer(200, EMAIL);
        mailsac.waitForEmail("a@mailsac.com", new Search().timeout(Duration.ofSeconds(90)));
        assertEquals(List.of("timeout=50", "timeout=50"),
                server.calls.stream().map(call -> call.query).collect(Collectors.toList()));
    }

    @Test
    void otherErrorsComeThrough() {
        server.answer(403, "{\"message\":\"Owned by another user\"}");
        MailsacException e = assertThrows(MailsacException.class, () -> mailsac.waitForEmail("a@mailsac.com"));
        assertEquals("403: Owned by another user", e.getMessage());
        assertEquals(403, e.status());
        assertFalse(e instanceof NoEmailException);
        server.answer(404, "{\"message\":\"The API route did not match a handler.\"}");
        e = assertThrows(MailsacException.class, () -> mailsac.waitForEmail("a@mailsac.com"));
        assertEquals("404: The API route did not match a handler.", e.getMessage());
        server.answer(502, "<html>bad gateway</html>");
        e = assertThrows(MailsacException.class, () -> mailsac.list("a@mailsac.com"));
        assertEquals("502: <html>bad gateway</html>", e.getMessage());
        server.answer(200, "<html>sign in to the wifi</html>");
        e = assertThrows(MailsacException.class, () -> mailsac.list("a@mailsac.com"));
        assertTrue(e.getMessage().endsWith("is not JSON: <html>sign in to the wifi</html>"), e.getMessage());
    }

    @Test
    void since() {
        server.answer(200, EMAIL);
        mailsac.waitForEmail("a@mailsac.com", new Search().since(Instant.parse("2027-01-31T09:00:00.5Z")));
        assertEquals("timeout=50&since=2027-01-31T09:00:00.500Z", server.calls.get(0).query);
    }

    @Test
    void listContentAndDelete() {
        byte[] raw = {(byte) 0xff, 0, 'r'};
        server.answer(200, "[" + LISTED + "]").answer(200, "grün").answer(200, "<p>x</p>").answer(200, raw).answer(200, "{}");
        List<Message> emails = mailsac.list("a+b@mailsac.com", 5);
        Message email = emails.get(0);
        assertEquals("grün", mailsac.text(email));
        assertEquals("<p>x</p>", mailsac.html(email));
        assertArrayEquals(raw, mailsac.raw(email));
        mailsac.delete(email);
        assertEquals(List.of("GET /api/addresses/a%2Bb@mailsac.com/messages", "GET /api/text/a@mailsac.com/abc-0",
                "GET /api/dirty/a@mailsac.com/abc-0", "GET /api/raw/a@mailsac.com/abc-0",
                "DELETE /api/addresses/a@mailsac.com/messages/abc-0"), asked());
        assertEquals("limit=5", server.calls.get(0).query);
    }

    @Test
    void anAddressCannotLeaveItsPath() {
        server.answer(200, "[]");
        assertEquals(List.of(), mailsac.list("../../me?x=1#@mailsac.com"));
        assertEquals(List.of("GET /api/addresses/..%2F..%2Fme%3Fx%3D1%23@mailsac.com/messages"), asked());
        assertNull(server.calls.get(0).query);
    }

    @Test
    void aListedEmailSaysThatItsTextIsMissing() {
        server.answer(200, "[" + LISTED + "]");
        Message email = mailsac.list("a@mailsac.com").get(0);
        assertTrue(assertThrows(MailsacException.class, email::text).getMessage().contains("mailsac.text(email)"));
        assertTrue(assertThrows(MailsacException.class, email::code).getMessage().contains("mailsac.text(email)"));
    }

    @Test
    void waitGoesOnAfterAShortOutage() {
        server.answer(502, "Bad gateway").answer(200, EMAIL);
        Search search = new Search().timeout(Duration.ofSeconds(5));
        assertEquals("482913", mailsac.waitForEmail("a@mailsac.com", search).code());
        assertEquals(2, server.calls.size());
    }

    @Test
    void noConnectionIsOurError() {
        Mailsac offline = new Mailsac("k", "http://127.0.0.1:9/api");
        MailsacException e = assertThrows(MailsacException.class, () -> offline.list("a@mailsac.com"));
        assertTrue(e.getMessage().startsWith("No connection to http://127.0.0.1:9/api: "), e.getMessage());
        assertEquals(0, e.status());
        Search search = new Search().timeout(Duration.ofSeconds(2));
        e = assertThrows(MailsacException.class, () -> offline.waitForEmail("a@mailsac.com", search));
        assertTrue(e.getMessage().startsWith("No connection"), e.getMessage());
    }

    @Test
    void anInterruptedWaitStops() {
        Thread.currentThread().interrupt();
        MailsacException e = assertThrows(MailsacException.class, () -> mailsac.waitForEmail("a@mailsac.com"));
        assertTrue(Thread.interrupted());
        assertTrue(e.getCause() instanceof InterruptedException);
    }

    @Test
    void theKeyComesFromTheEnvironment() {
        assertEquals("a", Mailsac.firstKey("a", "b"));
        assertEquals("b", Mailsac.firstKey(null, "b\n"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Mailsac.firstKey("", null));
        assertTrue(e.getMessage().contains("MAILSAC_KEY"));
        assertEquals("key-from-the-environment", System.getenv("MAILSAC_KEY"));
        assertFalse(new Mailsac().toString().contains("environment"));
    }

    @Test
    void newAddressAndEmptyMessage() {
        assertTrue(mailsac.newAddress("Signup").matches("signup-[0-9a-f]{16}@mailsac\\.com"));
        assertTrue(mailsac.newAddress("a", "team.msdc.co").endsWith("@team.msdc.co"));
        assertNotEquals(mailsac.newAddress(), mailsac.newAddress());
        Message empty = new Message(Map.of("text", "", "codes", List.of()));
        assertEquals("", empty.subject() + empty.sender() + empty.text());
        assertEquals(List.of(), empty.links());
        assertNull(empty.code());
    }

    @Test
    void authenticatorCode() {
        String saved = "0d1f7a52-3f0e-4c1b-8f57-1a2b5f2f7a11";
        server.answer(200, "{\"code\":\"012345\",\"secondsLeft\":21}").answer(200, "{\"code\":\"678901\",\"secondsLeft\":3}")
                .answer(400, "{\"message\":\"A key has only the letters A to Z and the digits 2 to 7.\"}");
        assertEquals("012345", mailsac.authenticatorCode("JBSW Y3DP"));
        assertEquals("678901", mailsac.authenticatorCode(saved));
        assertEquals(List.of("POST /api/authenticators/code", "GET /api/authenticators/" + saved + "/code"), asked());
        assertEquals("{\"key\":\"JBSW Y3DP\"}", server.calls.get(0).body);
        assertEquals("application/json", server.calls.get(0).headers.getFirst("Content-Type"));
        assertThrows(MailsacException.class, () -> mailsac.authenticatorCode("1"));
    }

    @Test
    void checkHtml() {
        server.answer(200, "{\"summary\":{\"fix\":1,\"notes\":1},\"findings\":[{\"level\":\"fix\","
                + "\"title\":\"Columns made with display: flex\",\"detail\":\"They stand below each other.\","
                + "\"fix\":\"Use a table.\",\"apps\":[\"Some app\"],\"where\":[{\"line\":17,\"code\":\"display:flex\"}]},"
                + "{\"level\":\"note\",\"title\":\"No language set\"}]}").answer(200, "{\"findings\":[]}");
        HtmlCheck check = mailsac.checkHtml("<p class=\"a\">grün 🎉</p>\n", "Hi");
        assertEquals(List.of("Columns made with display: flex (line 17, Some app). They stand below each other. Use a table."),
                check.fixes());
        assertEquals(List.of("No language set"), check.notes());
        assertEquals(Map.of("fix", 1L, "notes", 1L), check.fields().get("summary"));
        assertEquals(List.of(), mailsac.checkHtml("{{name}}", null, true).fixes());
        assertEquals(Map.of("html", "<p class=\"a\">grün 🎉</p>\n", "subject", "Hi", "template", false),
                Json.parse(server.calls.get(0).body));
        assertEquals(Map.of("html", "{{name}}", "template", true), Json.parse(server.calls.get(1).body));
    }

    @Test
    void theVersionIsTheOneInThePom() throws IOException {
        String pom = Files.readString(Path.of("pom.xml"));
        assertTrue(pom.contains("<artifactId>mailsac</artifactId>\n  <version>" + Mailsac.VERSION + "</version>"));
    }
}
