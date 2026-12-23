package com.soukly.messaging.live;

import java.util.UUID;

import com.soukly.messaging.conversation.MessageResponse;

/** What a stream writes, as the {@code data} of a Server-Sent Event named by {@link #name()}. */
public sealed interface LiveEvent {

    String name();

    /**
     * {@code message}: a new message in a conversation of the member, from the other side or from another device of
     * their own.
     *
     * @param unreadConversations the badge of the header after this message
     */
    record NewMessage(UUID conversationId, MessageResponse message, int unreadConversations) implements LiveEvent {

        @Override
        public String name() {
            return "message";
        }
    }

    /** {@code read}: the other side read the conversation; the member's own messages show "Read". */
    record Read(UUID conversationId) implements LiveEvent {

        @Override
        public String name() {
            return "read";
        }
    }

    /**
     * {@code unread}: the member read a conversation on another device; the badge changes.
     *
     * @param unreadConversations the badge of the header
     */
    record Unread(int unreadConversations) implements LiveEvent {

        @Override
        public String name() {
            return "unread";
        }
    }
}
