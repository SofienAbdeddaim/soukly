package com.soukly.messaging.conversation;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;

/**
 * A conversation as stored.
 *
 * @param listingTitle        copy of the listing when the conversation started
 * @param lastMessageSeq      {@code messages.seq} of the last message
 * @param lastMessagePreview  start of the last message, on one line
 * @param buyerLastReadSeq    last message the buyer has read, 0 for none
 * @param sellerLastReadSeq   last message the seller has read, 0 for none
 * @param buyerArchived       the buyer archived it (CHAT-05)
 * @param buyerBlocksSeller   the buyer blocked the seller, in any conversation (CHAT-05)
 * @param memberDeleted       one of the two members deleted their account (CHAT-05)
 */
record Conversation(UUID id, UUID listingId, UUID buyerId, UUID sellerId, String listingTitle,
        String listingPriceMode, Long listingPrice, URI listingThumbnailUrl, String listingStatus, Instant createdAt,
        long lastMessageSeq, Instant lastMessageAt, UUID lastSenderId, String lastMessagePreview,
        long buyerLastReadSeq, long sellerLastReadSeq, boolean buyerArchived, boolean sellerArchived,
        boolean buyerBlocksSeller, boolean sellerBlocksBuyer, boolean memberDeleted,
        boolean memberSuspended) {

    /** Status of listing-service in which the listing can be written about. */
    static final String ONLINE_STATUS = "PUBLISHED";

    boolean hasMember(UUID userId) {
        return buyerId.equals(userId) || sellerId.equals(userId);
    }

    Role roleOf(UUID userId) {
        return buyerId.equals(userId) ? Role.BUYER : Role.SELLER;
    }

    UUID counterpartOf(UUID userId) {
        return buyerId.equals(userId) ? sellerId : buyerId;
    }

    long lastReadSeqOf(UUID userId) {
        return buyerId.equals(userId) ? buyerLastReadSeq : sellerLastReadSeq;
    }

    boolean archivedBy(UUID userId) {
        return buyerId.equals(userId) ? buyerArchived : sellerArchived;
    }

    /** Whether {@code userId} blocked the other member. */
    boolean blockedBy(UUID userId) {
        return buyerId.equals(userId) ? buyerBlocksSeller : sellerBlocksBuyer;
    }

    /** Why no message can be sent any more, or null while the conversation is open. */
    Closure closure() {
        if (memberDeleted) {
            return Closure.ACCOUNT_DELETED;
        }
        if (memberSuspended) {
            return Closure.MEMBER_UNAVAILABLE;
        }
        if (buyerBlocksSeller || sellerBlocksBuyer) {
            return Closure.BLOCKED;
        }
        return ONLINE_STATUS.equals(listingStatus) ? null : Closure.LISTING_REMOVED;
    }
}
