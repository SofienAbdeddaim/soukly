package com.soukly.user.message;

import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.MessageEventEnvelope;
import com.soukly.common.event.MessageEvents;
import com.soukly.common.event.MessageSentData;
import com.soukly.user.event.InvalidEventException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.message-events} in the group {@code user-service} (CHAT-03): {@code message.sent} (push
 * notification and delayed email) and {@code conversation.read} (cancels the email). Every other type is ignored. A
 * failure is retried, then the message goes to {@code soukly.message-events.dlq} ({@code EventsConfig}).
 */
@Component
class MessageEventsConsumer {

    private static final Logger log = LoggerFactory.getLogger(MessageEventsConsumer.class);

    private static final TypeReference<MessageEventEnvelope<JsonNode>> ENVELOPE = new TypeReference<>() {
    };

    private final MessageNotifications notifications;
    private final JsonMapper json;

    MessageEventsConsumer(MessageNotifications notifications, JsonMapper json) {
        this.notifications = notifications;
        this.json = json;
    }

    @KafkaListener(topics = MessageEvents.TOPIC)
    void onEvent(ConsumerRecord<String, String> record) {
        MessageEventEnvelope<JsonNode> event = parse(record);
        switch (event.type()) {
            case MessageEvents.MESSAGE_SENT -> {
                JsonNode data = supported(event);
                notifications.sent(event.eventId(), event.userId(), new MessageSentData(
                        uuid(data, "conversationId", event), number(data, "sequence", event),
                        uuid(data, "listingId", event), text(data, "listingTitle", event),
                        uuid(data, "senderId", event), text(data, "preview", event),
                        data.path("recipientOnline").asBoolean(false)));
            }
            case MessageEvents.CONVERSATION_READ -> {
                JsonNode data = supported(event);
                notifications.read(event.eventId(), event.userId(), uuid(data, "conversationId", event),
                        number(data, "readUpTo", event));
            }
            default -> {
                // Not for user-service
            }
        }
    }

    private static JsonNode supported(MessageEventEnvelope<JsonNode> event) {
        if (event.schemaVersion() != MessageEvents.SCHEMA_VERSION) {
            throw new InvalidEventException("Unsupported schemaVersion " + event.schemaVersion() + " of event "
                    + event.eventId());
        }
        if (event.data() == null || !event.data().isObject()) {
            throw new InvalidEventException("Missing data in event " + event.eventId());
        }
        return event.data();
    }

    private static String text(JsonNode data, String member, MessageEventEnvelope<JsonNode> event) {
        JsonNode value = data.get(member);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new InvalidEventException("Missing data." + member + " in event " + event.eventId());
        }
        return value.asString();
    }

    private static UUID uuid(JsonNode data, String member, MessageEventEnvelope<JsonNode> event) {
        try {
            return UUID.fromString(text(data, member, event));
        } catch (IllegalArgumentException e) {
            throw new InvalidEventException("Invalid data." + member + " in event " + event.eventId());
        }
    }

    private static long number(JsonNode data, String member, MessageEventEnvelope<JsonNode> event) {
        JsonNode value = data.get(member);
        if (value == null || !value.canConvertToLong() || value.asLong() < 1) {
            throw new InvalidEventException("Missing data." + member + " in event " + event.eventId());
        }
        return value.asLong();
    }

    private MessageEventEnvelope<JsonNode> parse(ConsumerRecord<String, String> record) {
        MessageEventEnvelope<JsonNode> event;
        try {
            event = record.value() == null ? null : json.readValue(record.value(), ENVELOPE);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its type is kept.
            throw new InvalidEventException("Malformed message event at offset " + record.offset() + " of partition "
                    + record.partition() + ": " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.type() == null || event.userId() == null) {
            throw new InvalidEventException("Message event without eventId, type or userId at offset "
                    + record.offset() + " of partition " + record.partition());
        }
        log.debug("Message event {} of type {}", event.eventId(), event.type());
        return event;
    }
}
