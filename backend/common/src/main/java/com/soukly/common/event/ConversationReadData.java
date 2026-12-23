package com.soukly.common.event;

import java.util.UUID;

/**
 * Data of {@code conversation.read} (CHAT-03): the reader read the conversation, or answered it.
 *
 * @param conversationId the conversation
 * @param readUpTo       every message up to this {@link MessageSentData#sequence()} is read
 */
public record ConversationReadData(UUID conversationId, long readUpTo) {
}
