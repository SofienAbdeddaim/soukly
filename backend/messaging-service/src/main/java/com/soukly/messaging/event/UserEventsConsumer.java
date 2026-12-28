package com.soukly.messaging.event;

import java.util.Set;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserEvents;
import com.soukly.common.event.UserSuspendedData;
import com.soukly.messaging.conversation.ConversationLifecycle;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.user-events} in the group {@code messaging-service} and handles {@code user.deleted} (CHAT-05):
 * the conversations of the account are closed, then erased 30 days later; {@code user.suspended} and
 * {@code user.reinstated} (ADM-02): no message from or to the member while the suspension lasts. Every other type is
 * ignored.
 */
@Component
class UserEventsConsumer {

    private static final Set<String> HANDLED = Set.of(UserEvents.DELETED, UserEvents.SUSPENDED,
            UserEvents.REINSTATED);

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
        if (!HANDLED.contains(event.type())) {
            return;
        }
        if (event.schemaVersion() != UserEvents.SCHEMA_VERSION) {
            throw new InvalidEventException("Unsupported schemaVersion " + event.schemaVersion() + " of event "
                    + event.eventId());
        }
        switch (event.type()) {
            case UserEvents.SUSPENDED -> {
                UserSuspendedData data;
                try {
                    data = event.data() == null ? null : json.treeToValue(event.data(), UserSuspendedData.class);
                } catch (JacksonException e) {
                    throw new InvalidEventException("Malformed data of event " + event.eventId() + ": "
                            + e.getClass().getSimpleName());
                }
                lifecycle.memberSuspended(event.eventId(), event.userId(), data == null ? null : data.until(),
                        event.occurredAt());
            }
            case UserEvents.REINSTATED -> lifecycle.memberReinstated(event.eventId(), event.userId());
            default -> lifecycle.memberDeleted(event.eventId(), event.userId(), event.occurredAt());
        }
    }
}
