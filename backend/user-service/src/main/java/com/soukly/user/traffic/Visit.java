package com.soukly.user.traffic;

import java.util.Locale;
import java.util.Set;

/** The kinds of visits the dashboard tells apart, as stored in the database. */
final class Visit {

    static final String WEB = "WEB";
    static final String APP = "APP";
    static final String MOBILE = "MOBILE";
    static final String DESKTOP = "DESKTOP";
    static final String DIRECT = "DIRECT";

    private static final Set<String> SOURCES = Set.of(DIRECT, "FACEBOOK", "INSTAGRAM", "GOOGLE", "OTHER");

    private Visit() {
    }

    static String platform(String value) {
        return APP.equals(upper(value)) ? APP : WEB;
    }

    static String device(String value) {
        return DESKTOP.equals(upper(value)) ? DESKTOP : MOBILE;
    }

    static String source(String value) {
        String source = upper(value);
        return SOURCES.contains(source) ? source : DIRECT;
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
