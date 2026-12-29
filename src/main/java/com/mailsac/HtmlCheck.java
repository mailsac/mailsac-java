package com.mailsac;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What to fix in the HTML of an email. */
public final class HtmlCheck {
    private final Map<String, Object> fields;

    HtmlCheck(Map<String, Object> fields) {
        this.fields = fields;
    }

    /**
     * What to fix, a line each.
     *
     * @return the lines, none when the email is fine
     */
    public List<String> fixes() {
        return lines("fix");
    }

    /**
     * Smaller things worth a look, a line each.
     *
     * @return the lines
     */
    public List<String> notes() {
        return lines("note");
    }

    /**
     * Everything the check found, by the names in the API reference.
     *
     * @return strings, numbers, booleans, lists and maps
     */
    public Map<String, Object> fields() {
        return fields;
    }

    private List<String> lines(String level) {
        List<String> lines = new ArrayList<>();
        for (Object item : Json.list(fields.get("findings"))) {
            Map<String, Object> finding = Json.object(item);
            if (level.equals(finding.get("level"))) {
                List<String> about = new ArrayList<>();
                for (Object place : Json.list(finding.get("where"))) {
                    Object line = Json.object(place).get("line");
                    if (line != null) {
                        about.add("line " + line);
                    }
                }
                about.addAll(Json.strings(finding.get("apps")));
                StringBuilder text = new StringBuilder().append(finding.get("title"));
                if (!about.isEmpty()) {
                    text.append(" (").append(String.join(", ", about)).append(')');
                }
                String before = ". ";
                for (String part : List.of("detail", "fix")) {
                    if (finding.get(part) != null) {
                        text.append(before).append(finding.get(part));
                        before = " ";
                    }
                }
                lines.add(text.toString());
            }
        }
        return List.copyOf(lines);
    }
}
