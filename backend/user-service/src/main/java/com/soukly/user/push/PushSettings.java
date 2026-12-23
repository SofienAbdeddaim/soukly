package com.soukly.user.push;

/**
 * Notification settings of an account (MOB-06, CHAT-03): one switch per type, every one on until the member changes them.
 *
 * @param listingExpiring a listing expires soon
 * @param postPublished   a listing was posted on Facebook or Instagram
 * @param postFailed      a post failed, or a network must be connected again
 * @param newMessage      a member wrote (CHAT-03): push notification
 * @param newMessageEmail a message is still unread after a while (CHAT-03): email
 */
public record PushSettings(boolean listingExpiring, boolean postPublished, boolean postFailed, boolean newMessage,
        boolean newMessageEmail) {

    static final PushSettings ALL_ON = new PushSettings(true, true, true, true, true);

    boolean allows(PushKind kind) {
        return switch (kind) {
            case LISTING_EXPIRING -> listingExpiring;
            case POST_PUBLISHED -> postPublished;
            case POST_FAILED, CONNECTION_NEEDS_RECONNECT -> postFailed;
            case NEW_MESSAGE -> newMessage;
        };
    }
}
