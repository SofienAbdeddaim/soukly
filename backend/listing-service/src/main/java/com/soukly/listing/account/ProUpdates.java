package com.soukly.listing.account;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserProUpdatedData;
import com.soukly.listing.seller.SellerPros;

/** Applies {@code user.pro-updated} (PRO-01) to {@code seller_pros}, once per event. */
@Service
class ProUpdates {

    private static final Logger log = LoggerFactory.getLogger(ProUpdates.class);

    private final ProcessedEvents processed;
    private final SellerPros pros;
    private final Clock clock;

    ProUpdates(ProcessedEvents processed, SellerPros pros, Clock clock) {
        this.processed = processed;
        this.pros = pros;
        this.clock = clock;
    }

    @Transactional
    public void apply(UserEventEnvelope<UserProUpdatedData> event) {
        if (!processed.markProcessed(event.eventId(), clock.instant())) {
            log.info("User event {} was processed already", event.eventId());
            return;
        }
        UserProUpdatedData data = event.data();
        if (data == null || data.slug() == null || data.businessName() == null || data.businessType() == null) {
            throw new InvalidEventException("user.pro-updated without slug, businessName or businessType: "
                    + event.eventId());
        }
        UUID sellerId = event.userId();
        pros.apply(sellerId, data.slug(), data.businessName(), data.businessType(), data.verified(), data.active(),
                data.logoKey(), event.occurredAt());
        log.info("Pro profile of seller {} updated (active {}, verified {})", sellerId, data.active(),
                data.verified());
    }
}
