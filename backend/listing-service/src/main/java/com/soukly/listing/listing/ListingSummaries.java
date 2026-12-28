package com.soukly.listing.listing;

import java.net.URI;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.listing.photo.ListingPhotos;
import com.soukly.listing.photo.PhotoView;
import com.soukly.listing.seller.SuspendedSellers;

/**
 * What messaging-service keeps of a listing when a buyer writes to its seller (CHAT-01): the seller and the card shown
 * above the conversation. Never the seller's name, phone number or email.
 */
@Service
public class ListingSummaries {

    private final ListingRepository repository;
    private final ListingPhotos photos;
    private final SuspendedSellers suspended;
    private final Clock clock;

    ListingSummaries(ListingRepository repository, ListingPhotos photos, SuspendedSellers suspended, Clock clock) {
        this.repository = repository;
        this.photos = photos;
        this.suspended = suspended;
        this.clock = clock;
    }

    /**
     * @param sellerId     owner of the listing
     * @param title        null for a draft without a title
     * @param price        whole dinars, null "on quote"
     * @param thumbnailUrl 400 px WebP version of the cover, null without a READY photo
     * @param online       {@code PUBLISHED}, not past its expiry, and its seller is not suspended (ADM-02)
     */
    public record Summary(UUID id, UUID sellerId, ListingStatus status, String title, PriceMode priceMode, Long price,
            URI thumbnailUrl, boolean online) {
    }

    /** The listing, in any status; empty for an unknown id. */
    @Transactional(readOnly = true)
    public Optional<Summary> of(UUID id) {
        return repository.find(id).map(this::summary);
    }

    private Summary summary(Listing listing) {
        ListingStatus status = listing.status();
        if (status == ListingStatus.PUBLISHED && listing.expiresAt() != null
                && !listing.expiresAt().isAfter(clock.instant())) {
            status = ListingStatus.EXPIRED;
        }
        List<PhotoView> ready = photos.ready(listing.id());
        ListingContent content = listing.content();
        return new Summary(listing.id(), listing.ownerId(), status, content.title(), content.priceMode(),
                content.price(), ready.isEmpty() ? null : ready.getFirst().thumbnailUrl(),
                status == ListingStatus.PUBLISHED && !suspended.isSuspended(listing.ownerId()));
    }
}
