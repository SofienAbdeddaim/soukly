package com.soukly.user.moderation;

/**
 * Refusals of the account moderation endpoints (ADM-02), answered as {@code application/problem+json} with a stable
 * {@code code} the front end translates.
 */
public sealed class ModerationException extends RuntimeException {

    private final String code;

    ModerationException(String code, String message) {
        super(message, null, false, false);
        this.code = code;
    }

    public String code() {
        return code;
    }

    /** {@code 404}: unknown account, or an account already deleted. */
    public static final class MemberNotFound extends ModerationException {
        MemberNotFound() {
            super("member-not-found", "No such member");
        }
    }

    /**
     * {@code 409}: the decision does not apply; {@code code} tells why: {@code cannot-moderate-owner} (an owner, the
     * caller included), {@code not-suspended}.
     */
    public static final class NotAllowed extends ModerationException {
        NotAllowed(String code) {
            super(code, "Moderation not allowed: " + code);
        }
    }
}
