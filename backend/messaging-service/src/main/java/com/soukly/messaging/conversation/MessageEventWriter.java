package com.soukly.messaging.conversation;

import java.time.Clock;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.ConversationReadData;
import com.soukly.common.event.MessageEventEnvelope;
import com.soukly.common.event.MessageEvents;
import com.soukly.common.event.MessageSentData;
import com.soukly.messaging.live.LiveStreams;
import com.soukly.messaging.outbox.Outbox;

/**
 * Writes the message events (CHAT-03) in the outbox, in the transaction of the change: {@code message.sent} for the
 * recipient of every message, and {@code conversation.read} for a member who read a conversation or answered it while
 * it had unread messages. user-service sends the push notification and the delayed email from them.
 */
@Component
class MessageEventWriter {

    /** Start of the message in {@code message.sent}, for the push notification and the email. */
    static final int PREVIEW_LENGTH = 60;

    private final Outbox outbox;
    private final LiveStreams streams;
    private final Clock clock;

    MessageEventWriter(Outbox outbox, LiveStreams streams, Clock clock) {
        this.outbox = outbox;
        this.streams = streams;
        this.clock = clock;
    }

    @EventListener
    void messageAdded(ConversationEvents.MessageAdded event) {
        Conversation conversation = event.conversation();
        Message message = event.message();
        UUID sender = message.senderId();
        UUID recipient = conversation.counterpartOf(sender);
        outbox.write(new MessageEventEnvelope<>(UUID.randomUUID(), MessageEvents.MESSAGE_SENT,
                MessageEvents.SCHEMA_VERSION, message.createdAt(), recipient,
                new MessageSentData(conversation.id(), message.seq(), conversation.listingId(),
                        conversation.listingTitle(), sender, MessageBodies.preview(message.body(), PREVIEW_LENGTH),
                        streams.streamsOf(recipient) > 0)));
        if (conversation.lastMessageSeq() > conversation.lastReadSeqOf(sender)) {
            // Answering reads the conversation
            read(conversation.id(), sender, message.seq());
        }
    }

    @EventListener
    void read(ConversationEvents.Read event) {
        read(event.conversation().id(), event.reader(), event.conversation().lastMessageSeq());
    }

    private void read(UUID conversationId, UUID reader, long upTo) {
        outbox.write(new MessageEventEnvelope<>(UUID.randomUUID(), MessageEvents.CONVERSATION_READ,
                MessageEvents.SCHEMA_VERSION, clock.instant(), reader, new ConversationReadData(conversationId, upTo)));
    }
}
