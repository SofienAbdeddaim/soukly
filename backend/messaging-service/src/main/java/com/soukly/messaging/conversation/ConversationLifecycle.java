package com.soukly.messaging.conversation;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.messaging.directory.ListingDirectory;
import com.soukly.messaging.directory.ListingSummary;

/**
 * What the events of the other services change in the conversations (CHAT-05), once per event: the copy of a listing
 * after it changed, expired, was deactivated, renewed or deleted, and the accounts deleted. Then the purges.
 */
@Service
public class ConversationLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ConversationLifecycle.class);

    private final LifecycleRepository repository;
    private final ListingDirectory listings;
    private final Clock clock;

    ConversationLifecycle(LifecycleRepository repository, ListingDirectory listings, Clock clock) {
        this.repository = repository;
        this.listings = listings;
        this.clock = clock;
    }

    /**
     * Copies the listing again from listing-service into its conversations, whatever the event says: the summary is the
     * state now, so events that arrive late or twice change nothing wrong. A listing without conversation costs no
     * call. listing-service down: the exception makes the consumer retry.
     */
    @Transactional
    public void listingChanged(UUID eventId, UUID listingId) {
        if (!repository.hasConversations(listingId) || !repository.markProcessed(eventId, clock.instant())) {
            return;
        }
        Optional<ListingSummary> listing = listings.summary(listingId);
        int conversations = listing.map(summary -> repository.refreshListing(summary, clock.instant()))
                .orElseGet(() -> repository.listingErased(listingId, clock.instant()));
        log.debug("Listing {} copied again in {} conversations", listingId, conversations);
    }

    /** Closes the conversations of a deleted account at once; the purge erases them 30 days later. */
    @Transactional
    public void memberDeleted(UUID eventId, UUID userId, Instant deletedAt) {
        if (repository.markProcessed(eventId, clock.instant())) {
            repository.memberDeleted(userId, deletedAt == null ? clock.instant() : deletedAt);
        }
    }

    /** {@code user.suspended} (ADM-02): no message from or to the member until {@code user.reinstated}. */
    @Transactional
    public void memberSuspended(UUID eventId, UUID userId, Instant until, Instant at) {
        if (repository.markProcessed(eventId, clock.instant())) {
            repository.memberSuspended(userId, until, at == null ? clock.instant() : at);
        }
    }

    /** {@code user.reinstated} (ADM-02): the conversations of the member take messages again. */
    @Transactional
    public void memberReinstated(UUID eventId, UUID userId) {
        if (repository.markProcessed(eventId, clock.instant())) {
            repository.memberReinstated(userId);
        }
    }

    /** Counts of one purge, for the log. */
    public record Purged(int inactive, int ofDeletedMembers, int processedEvents) {
    }

    @Transactional
    public Purged purge(Instant inactiveBefore, Instant membersDeletedBefore, Instant eventsBefore) {
        return new Purged(repository.deleteInactiveSince(inactiveBefore),
                repository.deleteOfMembersDeletedBefore(membersDeletedBefore),
                repository.deleteProcessedEventsBefore(eventsBefore));
    }
}
