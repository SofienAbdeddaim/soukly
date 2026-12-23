package com.soukly.messaging.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserEvents;
import com.soukly.messaging.conversation.ConversationLifecycle;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.user-events} in the group {@code messaging-service} and handles {@code user.deleted} (CHAT-05):
 * the conversations of the account are closed, then erased 30 days later. Every other type is ignored.
 */
@Component
class UserEventsConsumer {

    private static final TypeReference<UserEventEnvelope<JsonNode>> ENVELOPE = new TypeReference<>() {
    };

    private final ConversationLifecycle lifecycle;
    private final JsonMapper json;

    UserEventsConsumer(ConversationLifecycle lifecycle, JsonMapper json) {
        this.lifecycle = lifecycle;
        this.json = json;
    }

    @KafkaListener(topics = UserEvents.TOPIC)
    void onEvent(ConsumerRecord<String, String> record) {
        UserEventEnvelope<JsonNode> event;
        try {
            event = record.value() == null ? null : json.readValue(record.value(), ENVELOPE);
        } catch (JacksonException e) {
            throw new InvalidEventException("Malformed user event at offset " + record.offset() + " of partition "
                    + record.partition() + ": " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.type() == null || event.userId() == null) {
            throw new InvalidEventException("User event without eventId, type or userId at offset "
                    + record.offset() + " of partition " + record.partition());
        }
        if (!UserEvents.DELETED.equals(event.type())) {
            return;
        }
        if (event.schemaVersion() != UserEvents.SCHEMA_VERSION) {
            throw new InvalidEventException("Unsupported schemaVersion " + event.schemaVersion() + " of event "
                    + event.eventId());
        }
        lifecycle.memberDeleted(event.eventId(), event.userId(), event.occurredAt());
    }
}
