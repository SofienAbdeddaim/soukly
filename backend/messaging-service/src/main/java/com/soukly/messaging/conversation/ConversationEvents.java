package com.soukly.messaging.conversation;

import java.util.UUID;

/** Changes of a conversation, published inside the transaction and handled once it is committed (CHAT-02). */
final class ConversationEvents {

    private ConversationEvents() {
    }

    /** @param conversation as it was before the message */
    record MessageAdded(Conversation conversation, Message message) {
    }

    /** {@code reader} read the conversation up to its last message. */
    record Read(Conversation conversation, UUID reader) {
    }
}
