package com.soukly.user.session;

import java.time.Duration;
import java.time.Instant;

/**
 * A login, refresh or logout that cannot open or keep a session. The transaction still commits (failure counters,
 * revoked families). Never carries a token, an email or a password.
 */
public abstract sealed class SessionException extends RuntimeException {

    private SessionException(String message) {
        super(message, null, false, false);
    }

    /** Unknown email or wrong password: one answer for both. */
    public static final class InvalidCredentials extends SessionException {

        InvalidCredentials() {
            super("Invalid credentials");
        }
    }

    /** Right credentials, account still {@code PENDING_VERIFICATION}. */
    public static final class EmailNotVerified extends SessionException {

        EmailNotVerified() {
            super("Email not verified");
        }
    }

    /**
     * Right credentials, account suspended by an owner (ADM-02). Says until when, never why nor who reported.
     */
    public static final class AccountSuspended extends SessionException {

        private final Instant until;

        public AccountSuspended(Instant until) {
            super("Account suspended");
            this.until = until;
        }

        /** @return end of the suspension, {@code null} for a permanent one */
        public Instant until() {
            return until;
        }
    }

    /** Too many consecutive failures on this email: the attempt was not checked. */
    public static final class LoginThrottled extends SessionException {

        private final Duration retryAfter;

        LoginThrottled(Duration retryAfter) {
            super("Login throttled");
            this.retryAfter = retryAfter;
        }

        public Duration retryAfter() {
            return retryAfter;
        }
    }

    /** Refresh cookie missing, unknown or expired. */
    public static final class SessionExpired extends SessionException {

        SessionExpired() {
            super("Session expired");
        }
    }

    /** Refresh token of a revoked family: logged out, or a replaced token presented again (theft). */
    public static final class SessionRevoked extends SessionException {

        SessionRevoked() {
            super("Session revoked");
        }
    }
}
