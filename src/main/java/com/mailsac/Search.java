package com.mailsac;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Which email to wait for, and how long: {@code new Search().subject("Confirm").timeout(Duration.ofSeconds(90))}. */
public final class Search {
    final Map<String, String> query = new LinkedHashMap<>();
    Duration timeout = Duration.ofSeconds(60);

    /** Any email, for up to 60 seconds. */
    public Search() {}

    /**
     * Only an email whose subject contains this text.
     *
     * @param text a part of the subject, capital letters make no difference
     * @return this search
     */
    public Search subject(String text) {
        return set("subject", text);
    }

    /**
     * Only an email whose sender contains this text.
     *
     * @param text a part of the sender's name or address, capital letters make no difference
     * @return this search
     */
    public Search sender(String text) {
        return set("from", text);
    }

    /**
     * Only an email that arrived at this time or later.
     *
     * @param time older emails don't count
     * @return this search
     */
    public Search since(Instant time) {
        return set("since", time == null ? null : time.toString());
    }

    /**
     * How long to wait. Without it, 60 seconds.
     *
     * @param duration can be longer than a minute
     * @return this search
     */
    public Search timeout(Duration duration) {
        timeout = duration;
        return this;
    }

    private Search set(String name, String value) {
        if (value == null || value.isEmpty()) {
            query.remove(name);
        } else {
            query.put(name, value);
        }
        return this;
    }
}
