package com.mailsac;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** An email. */
public final class Message {
    private final Map<String, Object> fields;

    Message(Map<String, Object> fields) {
        this.fields = fields;
    }

    /**
     * The ID of the email.
     *
     * @return the ID
     */
    public String id() {
        return string(fields.get("_id"));
    }

    /**
     * The address the email was sent to.
     *
     * @return the address
     */
    public String address() {
        return string(fields.get("inbox"));
    }

    /**
     * The subject.
     *
     * @return the subject, empty when the email has none
     */
    public String subject() {
        return string(fields.get("subject"));
    }

    /**
     * The address of the sender.
     *
     * @return the address, empty when the email has none
     */
    public String sender() {
        for (Object sender : Json.list(fields.get("from"))) {
            return string(Json.object(sender).get("address"));
        }
        return "";
    }

    /**
     * The email as plain text.
     *
     * @return the text
     */
    public String text() {
        return string(read("text"));
    }

    /**
     * All links in the email.
     *
     * @return the links
     */
    public List<String> links() {
        return Json.strings(fields.get("links"));
    }

    /**
     * What looks like a one-time code, the most likely first.
     *
     * @return the codes
     */
    public List<String> codes() {
        return Json.strings(read("codes"));
    }

    /**
     * The most likely one-time code.
     *
     * @return the code, or null when there is none
     */
    public String code() {
        List<String> codes = codes();
        return codes.isEmpty() ? null : codes.get(0);
    }

    /**
     * When the email arrived.
     *
     * @return the time
     */
    public Instant received() {
        return Instant.parse(string(fields.get("received")));
    }

    /**
     * Everything the API says about the email, by the names in the API reference.
     *
     * @return strings, numbers, booleans, lists and maps
     */
    public Map<String, Object> fields() {
        return fields;
    }

    @Override
    public String toString() {
        return "Message[" + subject() + ", from " + sender() + ", to " + address() + "]";
    }

    private Object read(String field) {
        if (!fields.containsKey(field)) {
            throw new MailsacException(
                    "A listed email comes without its " + field + ". Use mailsac.text(email) or waitForEmail.", 0, null);
        }
        return fields.get(field);
    }

    private static String string(Object value) {
        return value == null ? "" : value.toString();
    }
}
