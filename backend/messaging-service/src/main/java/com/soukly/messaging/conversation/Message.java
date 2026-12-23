package com.soukly.messaging.conversation;

import java.time.Instant;
import java.util.UUID;

/** @param seq order of the messages, across every conversation */
record Message(long seq, UUID id, UUID conversationId, UUID senderId, String body, Instant createdAt) {
}
