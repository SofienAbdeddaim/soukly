package com.soukly.listing.view;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The views of a listing: each visitor who opens the page of an online listing counts once a day (Africa/Tunis),
 * its owner never. The visitors are only kept until the next day, to count them once.
 */
@Service
public class ViewService {

    /** The day of a view is the Tunisian one. */
    static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private final ViewRepository repository;
    private final Clock clock;

    ViewService(ViewRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Counts a view of {@code listingId} by {@code visitorId}. Nothing happens for an unknown listing, a listing that
     * is not online, a view by its owner or a second view the same day.
     *
     * @return true when the view was counted
     */
    @Transactional
    public boolean record(UUID listingId, UUID visitorId) {
        LocalDate today = today();
        if (!repository.recordVisitor(listingId, visitorId, today, clock.instant())) {
            return false;
        }
        repository.increment(listingId, today);
        return true;
    }

    /** Erases the visitors of the days before yesterday; yesterday's stay so that a view around midnight counts once. */
    @Transactional
    public int purge() {
        return repository.purgeBefore(today().minusDays(1));
    }

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }
}
