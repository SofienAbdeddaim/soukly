package com.soukly.listing.account;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.listing.listing.ListingDeletion;
import com.soukly.listing.moderation.ModerationService;
import com.soukly.listing.seller.SellerPros;

/**
 * Deletes the listings of a deleted account (AUTH-05) with the rules of ANN-05, and its reports (ADM-01). The event is recorded in
 * {@code processed_events} in the same transaction: a second delivery does nothing, and a failure rolls the record
 * back so that the retry deletes the listings.
 */
@Service
class DeletedAccounts {

    private static final Logger log = LoggerFactory.getLogger(DeletedAccounts.class);

    private final ProcessedEvents processed;
    private final ListingDeletion deletion;
    private final SellerPros pros;
    private final ModerationService moderation;
    private final Clock clock;

    DeletedAccounts(ProcessedEvents processed, ListingDeletion deletion, SellerPros pros, ModerationService moderation,
            Clock clock) {
        this.processed = processed;
        this.deletion = deletion;
        this.pros = pros;
        this.moderation = moderation;
        this.clock = clock;
    }

    @Transactional
    public void deleteListings(UUID eventId, UUID userId) {
        if (!processed.markProcessed(eventId, clock.instant())) {
            log.info("User event {} was processed already: listings not deleted again", eventId);
            return;
        }
        int deleted = deletion.deleteAllOf(userId);
        pros.delete(userId);
        // Their reports of other listings go too (ADM-01)
        int reports = moderation.forgetReporter(userId);
        log.info("Account {} deleted: {} listing(s) deleted, {} report(s) erased", userId, deleted, reports);
    }
}
