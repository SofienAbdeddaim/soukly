package com.soukly.common.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Envelope shared by every message event ({@code docs/events/message-events.md}): the one of the user and social
 * events, keyed by the account the event concerns.
 *
 * @param eventId       deduplication key of the consumers
 * @param schemaVersion version of {@code data} for this type
 * @param occurredAt    when the change happened
 * @param userId        the account the event concerns (recipient, reader), also the message key
 * @param <T>           type of {@code data}: a record of this package for a producer, a JSON tree for a consumer
 */
public record MessageEventEnvelope<T>(UUID eventId, String type, int schemaVersion, Instant occurredAt, UUID userId,
        T data) {
}
