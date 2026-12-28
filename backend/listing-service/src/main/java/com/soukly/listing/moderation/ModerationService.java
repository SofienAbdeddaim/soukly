package com.soukly.listing.moderation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.listing.listing.Listing;
import com.soukly.listing.listing.ListingContent;
import com.soukly.listing.listing.ListingModerationActions;
import com.soukly.listing.listing.ListingModerationState;
import com.soukly.listing.listing.ListingModerationStates;
import com.soukly.listing.listing.ListingNotFoundException;
import com.soukly.listing.listing.ListingService;
import com.soukly.listing.listing.ListingStatus;
import com.soukly.listing.listing.ModerationReason;
import com.soukly.listing.photo.ListingPhotos;
import com.soukly.listing.seller.SellerDirectory;
import com.soukly.listing.seller.SellerProfile;
import com.soukly.listing.seller.SellerUnavailableException;

/**
 * Reports of the members and decisions of the owners of Soukly (ADM-01). A member reports a listing that is online
 * and not theirs, once per listing (the last report wins), within {@link ModerationProperties#maxReports()}; enough
 * scam reports hide the listing from the search until an owner keeps or removes it. Every decision is recorded in
 * {@code moderation_actions}.
 */
@Service
@EnableConfigurationProperties(ModerationProperties.class)
public class ModerationService {

    private static final Logger log = LoggerFactory.getLogger(ModerationService.class);

    /** Listings shown at once in the queue. */
    static final int QUEUE_SIZE = 50;

    static final int MAX_TEXT = 500;

    private static final String CURRENCY = "TND";

    private final ModerationRepository repository;
    private final ListingService listings;
    private final ListingModerationActions actions;
    private final ListingModerationStates states;
    private final ListingPhotos photos;
    private final SellerDirectory sellers;
    private final ModerationProperties properties;
    private final Clock clock;

    ModerationService(ModerationRepository repository, ListingService listings, ListingModerationActions actions,
            ListingModerationStates states, ListingPhotos photos, SellerDirectory sellers,
            ModerationProperties properties, Clock clock) {
        this.repository = repository;
        this.listings = listings;
        this.actions = actions;
        this.states = states;
        this.photos = photos;
        this.sellers = sellers;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Records the report of {@code reporterId}, and hides the listing from the search when enough members reported it
     * as a scam within {@link ModerationProperties#scamWindow()}.
     *
     * @param comment trimmed already, at most {@link #MAX_TEXT} characters, null when none
     * @throws ListingNotFoundException    unknown listing or a draft
     * @throws com.soukly.listing.listing.ListingGoneException a listing that is not online
     * @throws com.soukly.listing.listing.OwnListingException  a listing of {@code reporterId}
     * @throws ReportLimitReachedException the member sent too many reports within the window
     */
    @Transactional
    public void report(UUID reporterId, UUID listingId, ModerationReason reason, String comment) {
        listings.contactable(reporterId, listingId);
        Instant now = now();
        repository.lockReporter(reporterId);
        Instant since = now.minus(properties.reportWindow());
        if (repository.countReportsSince(reporterId, listingId, since) >= properties.maxReports()) {
            Instant oldest = repository.oldestReportSince(reporterId, since).orElse(now);
            Duration retryAfter = Duration.between(now, oldest.plus(properties.reportWindow()));
            throw new ReportLimitReachedException(retryAfter.compareTo(Duration.ofSeconds(1)) < 0
                    ? Duration.ofSeconds(1) : retryAfter.truncatedTo(ChronoUnit.SECONDS).plusSeconds(1));
        }
        // The listing locked: two reports in parallel count each other for the threshold
        actions.lock(listingId);
        repository.upsertReport(listingId, reporterId, reason, comment, now);
        if (reason == ModerationReason.SCAM && repository.countOpenScamSince(listingId,
                now.minus(properties.scamWindow())) >= properties.scamThreshold()) {
            boolean hidden = states.find(listingId).map(ListingModerationState::hiddenUntilReview).orElse(false);
            if (!hidden) {
                repository.hide(listingId, now);
                log.info("Listing {} hidden from the search until review after scam reports", listingId);
            }
        }
    }

    /**
     * @param removed the listings removed by an owner, instead of those with open reports
     */
    @Transactional(readOnly = true)
    public ModerationResponses.Queue queue(boolean removed) {
        List<ModerationRepository.QueueRow> rows = removed ? repository.removedQueue(QUEUE_SIZE)
                : repository.openQueue(QUEUE_SIZE);
        List<ModerationResponses.QueueItem> items = rows.stream()
                .map(this::item)
                .filter(Objects::nonNull)
                .toList();
        return new ModerationResponses.Queue(items, repository.countOpenListings());
    }

    /** Listings with at least one open report, for the dashboard and the daily email of the owners. */
    @Transactional(readOnly = true)
    public long openCount() {
        return repository.countOpenListings();
    }

    /** @throws ListingNotFoundException unknown listing, or one never reported nor removed */
    @Transactional(readOnly = true)
    public ModerationResponses.Detail detail(UUID listingId) {
        ModerationRepository.QueueRow row = repository.row(listingId).orElseThrow(ListingNotFoundException::new);
        ModerationResponses.QueueItem item = item(row);
        List<ModerationResponses.Report> reports = repository.reports(listingId).stream()
                .map(r -> new ModerationResponses.Report(r.reason(), r.comment(), r.status(), r.createdAt()))
                .toList();
        List<ModerationResponses.Action> history = repository.actions(listingId).stream()
                .map(a -> new ModerationResponses.Action(a.actorId(), a.action(), a.reason(), a.note(), a.createdAt()))
                .toList();
        if (item == null || (reports.isEmpty() && history.isEmpty())) {
            throw new ListingNotFoundException();
        }
        ModerationResponses.Removal removal = states.find(listingId)
                .filter(ListingModerationState::removed)
                .map(state -> new ModerationResponses.Removal(state.removedAt(), state.removedReason(),
                        state.removedNote()))
                .orElse(null);
        return new ModerationResponses.Detail(item, removal, reports, history);
    }

    /** Keeps the listing: its open reports are dismissed and it is back in the search if it was hidden. */
    @Transactional
    public void keep(UUID actorId, UUID listingId) {
        Listing listing = actions.lock(listingId);
        Instant now = now();
        repository.closeOpenReports(listingId, "DISMISSED", now);
        if (!states.removed(listing.id())) {
            repository.clear(listingId);
        }
        repository.insertAction(listingId, actorId, ModerationAction.KEEP, null, null, now);
        log.info("Listing {} kept by owner {}", listingId, actorId);
    }

    /**
     * Removes the listing: hidden ({@code 410}), not editable nor renewable by its seller, who gets an email through
     * {@code listing.removed}; its open reports are closed as {@code ACTIONED}.
     *
     * @param note trimmed already, at most {@link #MAX_TEXT} characters, null when none
     * @throws ModerationConflictException a deleted listing, or one removed already
     */
    @Transactional
    public void remove(UUID actorId, UUID listingId, ModerationReason reason, String note) {
        Listing listing = actions.lock(listingId);
        if (listing.status() == ListingStatus.DELETED) {
            throw new ModerationConflictException("listing.deleted");
        }
        if (states.removed(listingId)) {
            throw new ModerationConflictException("listing.removed-already");
        }
        Instant now = now();
        actions.remove(listing, reason, note, now);
        repository.markRemoved(listingId, reason, note, now);
        repository.closeOpenReports(listingId, "ACTIONED", now);
        repository.insertAction(listingId, actorId, ModerationAction.REMOVE, reason, note, now);
        log.info("Listing {} removed by owner {} for {}", listingId, actorId, reason);
    }

    /**
     * Puts a removed listing back: online until its expiry date, or expired.
     *
     * @throws ModerationConflictException a listing that is not removed
     */
    @Transactional
    public void restore(UUID actorId, UUID listingId) {
        Listing listing = actions.lock(listingId);
        if (listing.status() != ListingStatus.INACTIVE || !states.removed(listingId)) {
            throw new ModerationConflictException("listing.not-removed");
        }
        Instant now = now();
        actions.restore(listing, now);
        repository.clear(listingId);
        repository.insertAction(listingId, actorId, ModerationAction.RESTORE, null, null, now);
        log.info("Listing {} restored by owner {}", listingId, actorId);
    }

    /** The reports of a deleted account (AUTH-05). */
    @Transactional
    public int forgetReporter(UUID reporterId) {
        return repository.deleteReportsOf(reporterId);
    }

    /** Null when the listing is gone since the row was read. */
    private ModerationResponses.QueueItem item(ModerationRepository.QueueRow row) {
        Listing listing = actions.find(row.listingId()).orElse(null);
        if (listing == null) {
            return null;
        }
        ListingContent content = listing.content();
        SellerProfile profile;
        try {
            profile = sellers.profile(row.ownerId()).orElse(null);
        } catch (SellerUnavailableException e) {
            profile = null;
        }
        ModerationResponses.Seller seller = new ModerationResponses.Seller(row.ownerId(),
                profile == null ? null : profile.displayName(), profile == null ? null : profile.memberSince());
        return new ModerationResponses.QueueItem(listing.id(), listing.status(), content.title(), content.kind(),
                content.categoryCode(), content.priceMode(), content.price(), CURRENCY,
                row.coverId() == null ? null : photos.thumbnailUrl(listing.id(), row.coverId()), seller,
                row.reporters(), row.reasons(), row.firstReportedAt(), row.lastReportedAt(), row.hiddenUntilReview(),
                row.otherOpenReports(), row.removedAt());
    }

    /** Truncated to the precision of PostgreSQL, so that an answer and a later reading agree. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
