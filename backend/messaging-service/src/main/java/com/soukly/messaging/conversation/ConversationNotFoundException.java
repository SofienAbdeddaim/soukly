package com.soukly.messaging.conversation;

/** Unknown conversation, or one the caller is not part of: both are answered {@code 404}. */
public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException() {
        super("Conversation not found", null, false, false);
    }
}
