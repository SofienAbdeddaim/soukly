package com.soukly.listing.listing;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.listing.outbox.Outbox;

/**
 * Status changes made by an owner of Soukly (ADM-01), in the transaction of the moderation package that records the
 * decision. A removed listing becomes {@code INACTIVE} (its page answers {@code 410}, it leaves the search) and
 * writes {@code listing.deactivated} when it was online, then {@code listing.removed}; a restored one is online again
 * until its expiry date, or expired.
 */
@Service
public class ListingModerationActions {

    private final ListingRepository repository;
    private final ListingEventFactory events;
    private final Outbox outbox;

    ListingModerationActions(ListingRepository repository, ListingEventFactory events, Outbox outbox) {
        this.repository = repository;
        this.events = events;
        this.outbox = outbox;
    }

    /** A listing as stored, whatever its owner and status. */
    @Transactional(readOnly = true)
    public Optional<Listing> find(UUID id) {
        return repository.find(id);
    }

    /**
     * Locks a listing until the end of the transaction, whatever its owner.
     *
     * @throws ListingNotFoundException unknown listing or a draft, which nobody else sees
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Listing lock(UUID id) {
        return repository.findForUpdate(id)
                .filter(listing -> listing.status() != ListingStatus.DRAFT)
                .orElseThrow(ListingNotFoundException::new);
    }

    /**
     * @param listing locked by {@link #lock(UUID)}, not deleted nor removed already
     * @throws TransitionNotAllowedException a deleted listing
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Listing remove(Listing listing, ModerationReason reason, String note, Instant now) {
        if (listing.status() == ListingStatus.DELETED) {
            throw new TransitionNotAllowedException(ListingAction.DEACTIVATE, listing.status());
        }
        Listing removed = listing.removed(now);
        repository.updateStatus(removed);
        if (listing.status() == ListingStatus.PUBLISHED) {
            outbox.write(events.deactivated(removed, now));
        }
        outbox.write(events.removed(removed, reason, note, now));
        return removed;
    }

    /**
     * @param listing locked by {@link #lock(UUID)}, removed by Soukly
     * @return the listing online again ({@code listing.renewed} written, without a new expiry date), or expired
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Listing restore(Listing listing, Instant now) {
        Listing restored = listing.restored(now);
        repository.updateStatus(restored);
        if (restored.status() == ListingStatus.PUBLISHED) {
            outbox.write(events.renewed(restored, now));
        }
        return restored;
    }
}
