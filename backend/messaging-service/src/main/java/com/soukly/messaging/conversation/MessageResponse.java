package com.soukly.messaging.conversation;

import java.time.Instant;
import java.util.UUID;

/**
 * A message as a member of its conversation sees it.
 *
 * @param read for a message of the caller, whether the other member has read it; always true otherwise
 */
public record MessageResponse(UUID id, String body, boolean sentByMe, Instant sentAt, boolean read) {

    static MessageResponse of(Message message, UUID userId, long counterpartLastReadSeq) {
        boolean mine = message.senderId().equals(userId);
        return new MessageResponse(message.id(), message.body(), mine, message.createdAt(),
                !mine || message.seq() <= counterpartLastReadSeq);
    }
}
