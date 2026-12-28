package com.soukly.user.moderation;

import java.time.Duration;
import java.time.Instant;

/** How long an owner suspends an account (ADM-02). */
public enum SuspensionDuration {
    DAYS_7(Duration.ofDays(7)), DAYS_30(Duration.ofDays(30)), PERMANENT(null);

    private final Duration length;

    SuspensionDuration(Duration length) {
        this.length = length;
    }

    /** @return the end of a suspension that starts at {@code start}, {@code null} for a permanent one */
    Instant endFrom(Instant start) {
        return length == null ? null : start.plus(length);
    }
}
