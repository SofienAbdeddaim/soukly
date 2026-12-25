package com.soukly.user.pro;

/**
 * Refusals of the pro endpoints (PRO-01), answered by {@code ApiExceptionHandler} as {@code application/problem+json}
 * with a stable {@code code} the front end translates.
 */
public sealed class ProException extends RuntimeException {

    private final String code;

    ProException(String code, String message) {
        super(message, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** {@code 404}: the account has no pro profile, or the shop page does not exist. */
    public static final class NotFound extends ProException {
        NotFound() {
            super("pro-not-found", "No pro profile");
        }
    }

    /** {@code 410}: the pro went back to a private account, or their account is closed. */
    public static final class Gone extends ProException {
        Gone() {
            super("pro-gone", "Shop closed");
        }
    }

    /**
     * {@code 409}: the badge cannot be asked now; {@code code} tells why: {@code badge-already-requested},
     * {@code badge-already-verified}, {@code registration-number-required}, {@code published-listing-required},
     * {@code phone-verification-required}.
     */
    public static final class BadgeNotAllowed extends ProException {
        BadgeNotAllowed(String code) {
            super(code, "Badge request not allowed: " + code);
        }
    }

    /** {@code 409}: an owner's decision on a badge that is not in the right state ({@code badge-not-requested}...). */
    public static final class DecisionNotAllowed extends ProException {
        DecisionNotAllowed(String code) {
            super(code, "Decision not allowed: " + code);
        }
    }

    /** {@code 503}: listing-service did not answer, so the published listings could not be counted. */
    public static final class ListingsUnavailable extends ProException {
        ListingsUnavailable() {
            super("listings-unavailable", "listing-service unavailable");
        }
    }
}
