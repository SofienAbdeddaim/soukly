package com.soukly.messaging.conversation;

import java.time.Duration;

/** Too many conversations started or messages sent: answered {@code 429} with {@code Retry-After}. */
public class LimitReachedException extends RuntimeException {

    public enum Kind {
        /** Problem type {@code conversation-limit-reached}. */
        CONVERSATIONS,
        /** Problem type {@code message-limit-reached}. */
        MESSAGES
    }

    private final Kind kind;
    private final Duration retryAfter;

    public LimitReachedException(Kind kind, Duration retryAfter) {
        super("Limit reached: " + kind, null, false, false);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() {
        return kind;
    }

    /** At least one second. */
    public Duration retryAfter() {
        return retryAfter;
    }
}
