package com.soukly.user.pro;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserEvents;
import com.soukly.common.event.UserProUpdatedData;
import com.soukly.user.outbox.Outbox;

/**
 * Writes {@code user.pro-updated} (docs/events/user-events.md) in the transaction of every change listing-service
 * shows: business name, address, type, logo, badge, approval, closing. Only what the shop page shows publicly, never
 * the registration number. A profile the owners have not approved is sent as closed ({@code active: false}), so
 * listing-service shows nothing of it.
 */
@Component
class ProEvents {

    private final Outbox outbox;

    ProEvents(Outbox outbox) {
        this.outbox = outbox;
    }

    void updated(ProProfile pro, Instant now) {
        outbox.write(new UserEventEnvelope<>(UUID.randomUUID(), UserEvents.PRO_UPDATED, UserEvents.SCHEMA_VERSION, now,
                pro.userId(), new UserProUpdatedData(pro.open(), pro.slug(), pro.businessName(),
                        pro.businessType().name(), pro.verified(), pro.logoKey())));
    }
}
