package com.authlyn.modules.admin.service;

import java.util.Locale;

/** Builds "contains" patterns in which "%" and "_" typed by the user are matched literally. */
final class LikePattern {

    /** The queries must declare the same escape character. Not a backslash: SQL dialects treat that differently. */
    static final char ESCAPE = '!';

    private LikePattern() {
    }

    /** A lower-case pattern, or "%" (match anything) when {@code text} is null or blank. */
    static String containing(String text) {
        if (text == null || text.isBlank()) {
            return "%";
        }
        String escaped = text.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + escaped + "%";
    }
}
