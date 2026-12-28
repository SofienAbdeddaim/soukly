package com.soukly.listing.account;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserSuspendedData;
import com.soukly.listing.seller.SuspendedSellers;

/** Applies {@code user.suspended} and {@code user.reinstated} (ADM-02) to {@code suspended_sellers}, once per event. */
@Service
class Suspensions {

    private static final Logger log = LoggerFactory.getLogger(Suspensions.class);

    private final ProcessedEvents processed;
    private final SuspendedSellers sellers;
    private final Clock clock;

    Suspensions(ProcessedEvents processed, SuspendedSellers sellers, Clock clock) {
        this.processed = processed;
        this.sellers = sellers;
        this.clock = clock;
    }

    @Transactional
    public void suspended(UserEventEnvelope<UserSuspendedData> event) {
        if (!processed.markProcessed(event.eventId(), clock.instant())) {
            log.info("User event {} was processed already", event.eventId());
            return;
        }
        sellers.suspend(event.userId(), event.data() == null ? null : event.data().until(), event.occurredAt());
        log.info("Listings of seller {} hidden: account suspended", event.userId());
    }

    @Transactional
    public void reinstated(UserEventEnvelope<?> event) {
        if (!processed.markProcessed(event.eventId(), clock.instant())) {
            log.info("User event {} was processed already", event.eventId());
            return;
        }
        if (sellers.reinstate(event.userId())) {
            log.info("Listings of seller {} back: suspension ended", event.userId());
        }
    }
}
