package com.soukly.common.event;

import java.util.UUID;

/**
 * Data of {@code message.sent} (CHAT-03). The body of the message is never in the event, only its start.
 *
 * @param conversationId  the conversation
 * @param sequence        order of the message in the conversation; compared with {@link ConversationReadData#readUpTo()}
 * @param listingId       the listing the conversation is about
 * @param listingTitle    its title, as the conversation shows it
 * @param senderId        the member who wrote
 * @param preview         the first 60 characters of the message, on one line ({@code …} when cut)
 * @param recipientOnline the recipient had a page of Soukly open when it was sent (live stream of CHAT-02): no push
 */
public record MessageSentData(UUID conversationId, long sequence, UUID listingId, String listingTitle, UUID senderId,
        String preview, boolean recipientOnline) {
}
