package com.soukly.common.event;

/**
 * Topics and types of the user events, produced by user-service (AUTH-05). Contract: {@code docs/events/user-events.md}.
 */
public final class UserEvents {

    /** Every user event, keyed by {@code userId}. */
    public static final String TOPIC = "soukly.user-events";

    /** Messages a consumer could not process, with the cause in the {@code kafka_dlt-*} headers. */
    public static final String DLQ_TOPIC = "soukly.user-events.dlq";

    /** Data: empty object. listing-service deletes the listings of the account. */
    public static final String DELETED = "user.deleted";

    /**
     * Data: {@link UserProUpdatedData}. The pro profile of the account changed (PRO-01): listing-service shows the
     * business name and the "Verified pro" badge on the cards and the listing pages.
     */
    public static final String PRO_UPDATED = "user.pro-updated";

    /**
     * Data: {@link UserSuspendedData}. An owner of Soukly suspended the account (ADM-02): listing-service hides its
     * listings, messaging-service refuses its messages, until {@code user.reinstated}.
     */
    public static final String SUSPENDED = "user.suspended";

    /** Data: empty object. The suspension of the account ended (its end date, or lifted by an owner) (ADM-02). */
    public static final String REINSTATED = "user.reinstated";

    /** {@code schemaVersion} of every type today. */
    public static final int SCHEMA_VERSION = 1;

    private UserEvents() {
    }
}
