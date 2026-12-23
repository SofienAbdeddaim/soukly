package com.soukly.user.push;

/** The push notifications of the app (MOB-06); each one also keeps its email, when it has one. */
public enum PushKind {
    /** A listing expires soon (the reminder of ANN-03): opens "My listings". */
    LISTING_EXPIRING("listing-expiring"),
    /** A listing was posted on the seller's Facebook Page or Instagram account (SOC-06): opens the listing. */
    POST_PUBLISHED("post-published"),
    /** A post failed for good (SOC-06): opens "My networks". */
    POST_FAILED("post-failed"),
    /** A network refused the connection and must be connected again (SOC-06): opens "My networks". */
    CONNECTION_NEEDS_RECONNECT("needs-reconnect"),
    /** A member wrote about a listing (CHAT-03): opens the conversation. */
    NEW_MESSAGE("new-message");

    private final String code;

    PushKind(String code) {
        this.code = code;
    }

    /** In the data of the message and in the keys of the texts. */
    public String code() {
        return code;
    }
}
