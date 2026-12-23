package com.soukly.common.event;

/**
 * Topics and types of the message events, produced by messaging-service (CHAT-03). Contract:
 * {@code docs/events/message-events.md}.
 */
public final class MessageEvents {

    /** Every message event, keyed by {@code userId}: the member the event concerns. */
    public static final String TOPIC = "soukly.message-events";

    /** Messages a consumer could not process, with the cause in the {@code kafka_dlt-*} headers. */
    public static final String DLQ_TOPIC = "soukly.message-events.dlq";

    /**
     * Data: {@link MessageSentData}; {@code userId} is the recipient. user-service sends a push notification right away
     * and an email if the message is still unread after a delay.
     */
    public static final String MESSAGE_SENT = "message.sent";

    /**
     * Data: {@link ConversationReadData}; {@code userId} is the reader. user-service cancels the pending email of the
     * conversation.
     */
    public static final String CONVERSATION_READ = "conversation.read";

    /** {@code schemaVersion} of every type today. */
    public static final int SCHEMA_VERSION = 1;

    private MessageEvents() {
    }
}
