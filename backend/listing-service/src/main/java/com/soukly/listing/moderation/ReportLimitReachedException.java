package com.soukly.listing.moderation;

import java.time.Duration;

/** The member sent too many reports within the window ({@code 429}). */
public class ReportLimitReachedException extends RuntimeException {

    private final Duration retryAfter;

    ReportLimitReachedException(Duration retryAfter) {
        super("Report limit reached", null, false, false);
        this.retryAfter = retryAfter;
    }

    /** Until the oldest report of the window leaves it, at least one second. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
