package com.soukly.listing.account;

import java.util.Set;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserEvents;
import com.soukly.common.event.UserProUpdatedData;
import com.soukly.common.event.UserSuspendedData;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.user-events} in the group {@code listing-service} and handles {@code user.deleted}: the listings
 * of the account are deleted (AUTH-05), {@code user.suspended} and {@code user.reinstated}: its listings leave the
 * search while it lasts (ADM-02), and {@code user.pro-updated}: the business name and badge of a pro seller
 * shown on the cards and listing pages (PRO-01). Every other type is ignored. A failure is retried, then the message goes to
 * {@code soukly.user-events.dlq} ({@code UserEventsConfig}).
 */
@Component
class UserEventsConsumer {

    private static final Logger log = LoggerFactory.getLogger(UserEventsConsumer.class);

    private static final Set<String> HANDLED = Set.of(UserEvents.DELETED, UserEvents.PRO_UPDATED,
            UserEvents.SUSPENDED, UserEvents.REINSTATED);

    private static final TypeReference<UserEventEnvelope<JsonNode>> ENVELOPE = new TypeReference<>() {
    };

    private final DeletedAccounts deletedAccounts;
    private final ProUpdates proUpdates;
    private final Suspensions suspensions;
    private final JsonMapper json;

    UserEventsConsumer(DeletedAccounts deletedAccounts, ProUpdates proUpdates, Suspensions suspensions,
            JsonMapper json) {
        this.deletedAccounts = deletedAccounts;
        this.proUpdates = proUpdates;
        this.suspensions = suspensions;
        this.json = json;
    }

    @KafkaListener(topics = UserEvents.TOPIC)
    void onEvent(ConsumerRecord<String, String> record) {
        UserEventEnvelope<JsonNode> event = parse(record);
        if (!HANDLED.contains(event.type())) {
            return;
        }
        if (event.schemaVersion() != UserEvents.SCHEMA_VERSION) {
            throw new InvalidEventException("Unsupported schemaVersion " + event.schemaVersion() + " of event "
                    + event.eventId());
        }
        if (UserEvents.PRO_UPDATED.equals(event.type())) {
            UserProUpdatedData data;
            try {
                data = event.data() == null ? null : json.treeToValue(event.data(), UserProUpdatedData.class);
            } catch (JacksonException e) {
                throw new InvalidEventException("Malformed data of event " + event.eventId() + ": "
                        + e.getClass().getSimpleName());
            }
            proUpdates.apply(new UserEventEnvelope<>(event.eventId(), event.type(), event.schemaVersion(),
                    event.occurredAt(), event.userId(), data));
            return;
        }
        if (UserEvents.SUSPENDED.equals(event.type())) {
            UserSuspendedData data;
            try {
                data = event.data() == null ? null : json.treeToValue(event.data(), UserSuspendedData.class);
            } catch (JacksonException e) {
                throw new InvalidEventException("Malformed data of event " + event.eventId() + ": "
                        + e.getClass().getSimpleName());
            }
            suspensions.suspended(new UserEventEnvelope<>(event.eventId(), event.type(), event.schemaVersion(),
                    event.occurredAt(), event.userId(), data));
            return;
        }
        if (UserEvents.REINSTATED.equals(event.type())) {
            suspensions.reinstated(event);
            return;
        }
        deletedAccounts.deleteListings(event.eventId(), event.userId());
    }

    private UserEventEnvelope<JsonNode> parse(ConsumerRecord<String, String> record) {
        UserEventEnvelope<JsonNode> event;
        try {
            event = record.value() == null ? null : json.readValue(record.value(), ENVELOPE);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its type is kept.
            throw new InvalidEventException("Malformed user event at offset " + record.offset() + " of partition "
                    + record.partition() + ": " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.type() == null || event.userId() == null) {
            throw new InvalidEventException("User event without eventId, type or userId at offset "
                    + record.offset() + " of partition " + record.partition());
        }
        log.debug("User event {} of type {}", event.eventId(), event.type());
        return event;
    }
}
