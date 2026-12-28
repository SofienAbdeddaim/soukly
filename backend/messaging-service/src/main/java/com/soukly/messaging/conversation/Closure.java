package com.soukly.messaging.conversation;

import java.util.Locale;

/**
 * Why a conversation takes no more messages (CHAT-05); it stays readable. In the order they are checked: the account
 * of a member was deleted, the account of a member is suspended (ADM-02: "no longer available", never why), one
 * member blocked the other, the listing is no longer online (expired, deactivated or
 * deleted; a renewal opens it again).
 */
public enum Closure {
    ACCOUNT_DELETED, MEMBER_UNAVAILABLE, BLOCKED, LISTING_REMOVED;

    /** {@code account-deleted}, {@code member-unavailable}, {@code blocked}, {@code listing-removed}: the value of the API. */
    public String slug() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }
}
