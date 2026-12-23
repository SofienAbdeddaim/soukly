package com.soukly.messaging.conversation;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.soukly.messaging.live.LiveEvent;
import com.soukly.messaging.live.LiveStreams;

/**
 * Tells the open streams about a committed change (CHAT-02): the other member gets the new message and their badge,
 * the sender's other devices get their own message, and the sender learns when the other side read it. A change
 * whose transaction rolls back is never sent.
 */
@Component
class LiveNotifier {

    private final LiveStreams streams;
    private final ConversationRepository repository;

    LiveNotifier(LiveStreams streams, ConversationRepository repository) {
        this.streams = streams;
        this.repository = repository;
    }

    @TransactionalEventListener
    void messageAdded(ConversationEvents.MessageAdded event) {
        Conversation conversation = event.conversation();
        Message message = event.message();
        UUID sender = message.senderId();
        UUID recipient = conversation.counterpartOf(sender);
        streams.send(recipient, new LiveEvent.NewMessage(conversation.id(),
                MessageResponse.of(message, recipient, message.seq()), repository.unreadConversations(recipient)));
        streams.send(sender, new LiveEvent.NewMessage(conversation.id(),
                MessageResponse.of(message, sender, conversation.lastReadSeqOf(recipient)),
                repository.unreadConversations(sender)));
        // Answering reads the conversation: the other side's messages show "Read"
        if (conversation.lastMessageSeq() > conversation.lastReadSeqOf(sender)) {
            streams.send(recipient, new LiveEvent.Read(conversation.id()));
        }
    }

    @TransactionalEventListener
    void read(ConversationEvents.Read event) {
        Conversation conversation = event.conversation();
        streams.send(conversation.counterpartOf(event.reader()), new LiveEvent.Read(conversation.id()));
        streams.send(event.reader(), new LiveEvent.Unread(repository.unreadConversations(event.reader())));
    }
}
