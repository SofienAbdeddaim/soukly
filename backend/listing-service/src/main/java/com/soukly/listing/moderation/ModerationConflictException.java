package com.soukly.listing.moderation;

/**
 * A decision that the listing does not allow now ({@code 409}): removing a deleted or already removed listing,
 * restoring one that was not removed.
 */
public class ModerationConflictException extends RuntimeException {

    private final String code;

    ModerationConflictException(String code) {
        super("Moderation conflict: " + code, null, false, false);
        this.code = code;
    }

    /** {@code listing.deleted}, {@code listing.removed-already} or {@code listing.not-removed}. */
    public String code() {
        return code;
    }
}
