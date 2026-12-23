package com.soukly.messaging.conversation;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/**
 * A conversation as its member sees it in the inbox and above the messages (CHAT-01). The other member is only named:
 * never their id, email or phone number.
 *
 * @param role        side of the caller
 * @param counterpart the other member
 * @param unreadCount messages of the other member the caller has not read
 */
public record ConversationResponse(UUID id, Role role, ListingCard listing, Counterpart counterpart,
        LastMessage lastMessage, int unreadCount, Instant createdAt) {

    static final String CURRENCY = "TND";

    /**
     * Copy of the listing taken when the conversation started.
     *
     * @param price  whole dinars, null "on quote"
     * @param status status of the listing when the conversation started
     */
    public record ListingCard(UUID id, String title, String priceMode, Long price, String currency, URI thumbnailUrl,
            String status) {
    }

    /** @param displayName null when the account is closed or user-service did not answer */
    public record Counterpart(String displayName) {
    }

    /** @param preview start of the message, on one line */
    public record LastMessage(String preview, boolean sentByMe, Instant sentAt) {
    }

    static ConversationResponse of(Conversation c, UUID userId, String counterpartName, int unreadCount) {
        return new ConversationResponse(c.id(), c.roleOf(userId),
                new ListingCard(c.listingId(), c.listingTitle(), c.listingPriceMode(), c.listingPrice(), CURRENCY,
                        c.listingThumbnailUrl(), c.listingStatus()),
                new Counterpart(counterpartName),
                c.lastMessageAt() == null ? null
                        : new LastMessage(c.lastMessagePreview(), userId.equals(c.lastSenderId()), c.lastMessageAt()),
                unreadCount, c.createdAt());
    }
}
