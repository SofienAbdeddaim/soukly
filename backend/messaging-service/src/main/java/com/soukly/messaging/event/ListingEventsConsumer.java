package com.soukly.messaging.event;

import java.util.Set;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.EventEnvelope;
import com.soukly.common.event.ListingEvents;
import com.soukly.messaging.conversation.ConversationLifecycle;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.listing-events} in the group {@code messaging-service} (CHAT-05): when a listing with
 * conversations changes, expires, is deactivated, renewed or deleted, its copy in the conversations is read again from
 * listing-service, which closes or opens them. Only the envelope is read, so every {@code schemaVersion} works.
 */
@Component
class ListingEventsConsumer {

    /** The types that change what a conversation shows of its listing, or whether it takes messages. */
    static final Set<String> HANDLED = Set.of(ListingEvents.UPDATED, ListingEvents.EXPIRED, ListingEvents.DEACTIVATED,
            ListingEvents.RENEWED, ListingEvents.DELETED, ListingEvents.PUBLISHED);

    private static final TypeReference<EventEnvelope<JsonNode>> ENVELOPE = new TypeReference<>() {
    };

    private final ConversationLifecycle lifecycle;
    private final JsonMapper json;

    ListingEventsConsumer(ConversationLifecycle lifecycle, JsonMapper json) {
        this.lifecycle = lifecycle;
        this.json = json;
    }

    @KafkaListener(topics = ListingEvents.TOPIC)
    void onEvent(ConsumerRecord<String, String> record) {
        EventEnvelope<JsonNode> event;
        try {
            event = record.value() == null ? null : json.readValue(record.value(), ENVELOPE);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its type is kept.
            throw new InvalidEventException("Malformed listing event at offset " + record.offset() + " of partition "
                    + record.partition() + ": " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.type() == null || event.listingId() == null) {
            throw new InvalidEventException("Listing event without eventId, type or listingId at offset "
                    + record.offset() + " of partition " + record.partition());
        }
        if (HANDLED.contains(event.type())) {
            lifecycle.listingChanged(event.eventId(), event.listingId());
        }
    }
}
