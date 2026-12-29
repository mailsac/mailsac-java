package com.mailsac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class JsonTest {
    @Test
    void everyKindOfValue() {
        assertEquals(Map.of("a", Arrays.asList(1L, -2.5, 1e3, true, false, null), "b", Map.of(), "c", List.of()),
                Json.parse(" { \"a\" : [ 1 , -2.5 , 1E3 , true , false , null ] , \"b\" : { } , \"c\" : [ ] }\r\n\t"));
        assertEquals(1e30, Json.parse("1000000000000000000000000000000"));
    }

    @Test
    void escapesInText() {
        assertEquals("\"\\/\b\f\n\r\té🎉 ü", Json.parse("\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u00e9\\uD83C\\uDF89 ü\""));
    }

    @Test
    void whatIsQuotedReadsTheSame() {
        String text = "\"\\/\b\f\n\r\t\u0000\u001f é 🎉 \ud83c </script> \u2028";
        assertEquals(text, Json.parse(Json.quote(text)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "{", "[", "[1", "[1,", "[1,]", "[,1]", "[1 2]", "{\"a\"}", "{\"a\":}", "{\"a\":1,}", "{a:1}",
        "\"", "\"\\", "\"\\x\"", "\"\\u12\"", "\"\\u12g4\"", "\"\\u+123\"", "tru", "nul", "-", "1.2.3", "1 2", "[]]", "<html>"})
    void whatIsNotJson(String text) {
        assertThrows(IllegalArgumentException.class, () -> Json.parse(text));
    }

    @Test
    void aBottomlessListIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> Json.parse("[".repeat(100_000)));
    }
}
