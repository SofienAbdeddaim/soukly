package com.soukly.messaging.conversation;

import java.util.Locale;
import java.util.Optional;

/**
 * Filter of the inbox: every conversation, those where the member buys, those where the member sells, all but the
 * archived ones; and the archived ones (CHAT-05).
 */
public enum Box {
    ALL, BUYING, SELLING, ARCHIVED;

    public static Optional<Box> parse(String value) {
        if (value == null || value.isBlank()) {
            return Optional.of(ALL);
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
