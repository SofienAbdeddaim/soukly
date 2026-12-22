package com.soukly.common.event;

/**
 * Topics and types of the social events, produced by social-publisher (SOC-06). Contract:
 * {@code docs/events/social-events.md}.
 */
public final class SocialEvents {

    /** Every social event, keyed by {@code userId}. */
    public static final String TOPIC = "soukly.social-events";

    /** Messages a consumer could not process, with the cause in the {@code kafka_dlt-*} headers. */
    public static final String DLQ_TOPIC = "soukly.social-events.dlq";

    /**
     * Data: {@link SocialConnectionNeedsReconnectData}. A connection went to {@code NEEDS_RECONNECT}; user-service asks
     * the member to connect it again by email, at most once per connection and per 24 hours.
     */
    public static final String CONNECTION_NEEDS_RECONNECT = "social.connection.needs-reconnect";

    /**
     * Data: {@link SocialPostPublishedData}. A post of a listing on the seller's own Page or Instagram account was
     * published (MOB-06); user-service tells the seller by a push notification.
     */
    public static final String POST_PUBLISHED = "social.post.published";

    /**
     * Data: {@link SocialPostFailedData}. A post of a listing on the seller's own Page or Instagram account failed for
     * good (MOB-06); user-service tells the seller by a push notification.
     */
    public static final String POST_FAILED = "social.post.failed";

    /** Reason of a {@link #POST_FAILED} whose connection the network refused: {@link #CONNECTION_NEEDS_RECONNECT} too. */
    public static final String REASON_NEEDS_RECONNECT = "needs-reconnect";

    /** {@code schemaVersion} of every type today. */
    public static final int SCHEMA_VERSION = 1;

    private SocialEvents() {
    }
}
