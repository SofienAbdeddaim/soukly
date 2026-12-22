package com.soukly.user.social;

import java.util.Set;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.soukly.common.event.SocialEventEnvelope;
import com.soukly.common.event.SocialEvents;
import com.soukly.user.event.InvalidEventException;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads {@code soukly.social-events} in the group {@code user-service} and handles
 * {@code social.connection.needs-reconnect} (SOC-06): the email "connect again" and its push notification, and
 * {@code social.post.published} and {@code social.post.failed} (MOB-06): push notifications only. Every other type is
 * ignored. A failure is retried, then the message goes to {@code soukly.social-events.dlq} ({@code EventsConfig}).
 */
@Component
class SocialEventsConsumer {

    private static final Logger log = LoggerFactory.getLogger(SocialEventsConsumer.class);

    private static final TypeReference<SocialEventEnvelope<JsonNode>> ENVELOPE = new TypeReference<>() {
    };

    private static final Set<String> NETWORKS = Set.of("FACEBOOK", "INSTAGRAM");

    private final ReconnectReminders reminders;
    private final PostNotifications posts;
    private final JsonMapper json;

    SocialEventsConsumer(ReconnectReminders reminders, PostNotifications posts, JsonMapper json) {
        this.reminders = reminders;
        this.posts = posts;
        this.json = json;
    }

    @KafkaListener(topics = SocialEvents.TOPIC)
    void onEvent(ConsumerRecord<String, String> record) {
        SocialEventEnvelope<JsonNode> event = parse(record);
        switch (event.type()) {
            case SocialEvents.CONNECTION_NEEDS_RECONNECT -> {
                JsonNode data = supported(event);
                JsonNode accountName = data.get("accountName");
                reminders.remind(event.eventId(), event.userId(), network(event),
                        accountName != null && accountName.isString() ? accountName.asString() : null);
            }
            case SocialEvents.POST_PUBLISHED -> {
                JsonNode data = supported(event);
                posts.published(event.eventId(), event.userId(), listingId(event), network(event),
                        text(data, "title", event.eventId()));
            }
            case SocialEvents.POST_FAILED -> {
                JsonNode data = supported(event);
                JsonNode reason = data.get("reason");
                posts.failed(event.eventId(), event.userId(), network(event), text(data, "title", event.eventId()),
                        reason != null && reason.isString() ? reason.asString() : null);
            }
            default -> {
                // Not for user-service
            }
        }
    }

    /** The data of a type this consumer handles, in the version it reads. */
    private static JsonNode supported(SocialEventEnvelope<JsonNode> event) {
        if (event.schemaVersion() != SocialEvents.SCHEMA_VERSION) {
            throw new InvalidEventException("Unsupported schemaVersion " + event.schemaVersion() + " of event "
                    + event.eventId());
        }
        if (event.data() == null || !event.data().isObject()) {
            throw new InvalidEventException("Missing data in event " + event.eventId());
        }
        return event.data();
    }

    private static String network(SocialEventEnvelope<JsonNode> event) {
        JsonNode network = event.data().get("network");
        if (network == null || !network.isString() || !NETWORKS.contains(network.asString())) {
            throw new InvalidEventException("Missing or unknown data.network in event " + event.eventId());
        }
        return network.asString();
    }

    private static UUID listingId(SocialEventEnvelope<JsonNode> event) {
        String value = text(event.data(), "listingId", event.eventId());
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new InvalidEventException("Invalid data.listingId in event " + event.eventId());
        }
    }

    private static String text(JsonNode data, String member, UUID eventId) {
        JsonNode value = data.get(member);
        if (value == null || !value.isString() || value.asString().isBlank()) {
            throw new InvalidEventException("Missing data." + member + " in event " + eventId);
        }
        return value.asString();
    }

    private SocialEventEnvelope<JsonNode> parse(ConsumerRecord<String, String> record) {
        SocialEventEnvelope<JsonNode> event;
        try {
            event = record.value() == null ? null : json.readValue(record.value(), ENVELOPE);
        } catch (JacksonException e) {
            // The exception message may quote the payload: only its type is kept.
            throw new InvalidEventException("Malformed social event at offset " + record.offset() + " of partition "
                    + record.partition() + ": " + e.getClass().getSimpleName());
        }
        if (event == null || event.eventId() == null || event.type() == null || event.userId() == null) {
            throw new InvalidEventException("Social event without eventId, type or userId at offset "
                    + record.offset() + " of partition " + record.partition());
        }
        log.debug("Social event {} of type {}", event.eventId(), event.type());
        return event;
    }
}
