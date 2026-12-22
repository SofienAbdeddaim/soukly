package com.soukly.user.push;

/**
 * Notification settings of an account (MOB-06): one switch per type, every one on until the member changes them.
 *
 * @param listingExpiring a listing expires soon
 * @param postPublished   a listing was posted on Facebook or Instagram
 * @param postFailed      a post failed, or a network must be connected again
 */
public record PushSettings(boolean listingExpiring, boolean postPublished, boolean postFailed) {

    static final PushSettings ALL_ON = new PushSettings(true, true, true);

    boolean allows(PushKind kind) {
        return switch (kind) {
            case LISTING_EXPIRING -> listingExpiring;
            case POST_PUBLISHED -> postPublished;
            case POST_FAILED, CONNECTION_NEEDS_RECONNECT -> postFailed;
        };
    }
}
