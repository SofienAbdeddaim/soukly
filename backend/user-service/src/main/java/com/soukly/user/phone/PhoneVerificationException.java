package com.soukly.user.phone;

import java.time.Duration;

/** Refusals of phone verification (VER-01), answered as {@code application/problem+json} with their {@link #code()}. */
public sealed class PhoneVerificationException extends RuntimeException {

    private final String code;

    PhoneVerificationException(String code, String message) {
        super(message);
        this.code = code;
    }

    /** Slug of the problem type: {@code urn:soukly:problem:<code>}. */
    public String code() {
        return code;
    }

    /** No channel is configured in this environment: {@code 404}. */
    public static final class Unavailable extends PhoneVerificationException {
        Unavailable() {
            super("phone-verification-unavailable", "Phone verification is not available");
        }
    }

    /** The current number is verified already: {@code 409}. */
    public static final class AlreadyVerified extends PhoneVerificationException {
        AlreadyVerified() {
            super("phone-already-verified", "This number is verified already");
        }
    }

    /** Another active account verified this number: {@code 409}. Says nothing about that account. */
    public static final class Taken extends PhoneVerificationException {
        Taken() {
            super("phone-taken", "This number is already used by another account");
        }
    }

    /**
     * Too many codes, or asked again too soon: {@code 429} with {@code Retry-After}.
     *
     * @param retryAfter time left before another code may be asked for
     */
    public static final class Limited extends PhoneVerificationException {
        private final Duration retryAfter;

        Limited(String code, Duration retryAfter) {
            super(code, "Too many codes were asked for");
            this.retryAfter = retryAfter;
        }

        public Duration retryAfter() {
            return retryAfter;
        }
    }

    /** No code is waiting: never asked, expired, used, or dead after the wrong tries: {@code 400}. */
    public static final class CodeExpired extends PhoneVerificationException {
        CodeExpired() {
            super("code-expired", "The code is expired; ask for a new one");
        }
    }

    /** Wrong code: {@code 400} with the tries left; at 0 the code no longer works. */
    public static final class CodeInvalid extends PhoneVerificationException {
        private final int attemptsLeft;

        CodeInvalid(int attemptsLeft) {
            super("code-invalid", "The code is incorrect");
            this.attemptsLeft = attemptsLeft;
        }

        public int attemptsLeft() {
            return attemptsLeft;
        }
    }

    /** The provider did not take the message: {@code 502}; the member may try again or use the other channel. */
    public static final class DeliveryFailed extends PhoneVerificationException {
        DeliveryFailed() {
            super("code-delivery-failed", "The code could not be sent");
        }
    }
}
