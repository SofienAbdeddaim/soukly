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
 */
record Conversation(UUID id, UUID listingId, UUID buyerId, UUID sellerId, String listingTitle,
        String listingPriceMode, Long listingPrice, URI listingThumbnailUrl, String listingStatus, Instant createdAt,
        long lastMessageSeq, Instant lastMessageAt, UUID lastSenderId, String lastMessagePreview,
        long buyerLastReadSeq, long sellerLastReadSeq) {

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
}
