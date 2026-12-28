package com.soukly.listing.moderation;

import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.listing.listing.FieldError;
import com.soukly.listing.listing.InvalidListingException;
import com.soukly.listing.listing.ListingNotFoundException;

/**
 * The moderation queue of the owners of Soukly (ADM-01), {@code /api/listings/admin/**} at the gateway: the
 * {@code OWNER} role only, checked by the security configuration. Each decision answers the updated detail.
 */
@RestController
class ModerationController {

    private final ModerationService moderation;

    ModerationController(ModerationService moderation) {
        this.moderation = moderation;
    }

    /** @param status {@code open} (default): listings with open reports; {@code removed}: listings removed */
    @GetMapping("/listings/admin/reports")
    ResponseEntity<ModerationResponses.Queue> queue(@RequestParam(required = false) String status) {
        boolean removed;
        if (status == null || status.equals("open")) {
            removed = false;
        } else if (status.equals("removed")) {
            removed = true;
        } else {
            throw new InvalidListingException(List.of(new FieldError("status", "invalid")));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(moderation.queue(removed));
    }

    @GetMapping("/listings/admin/reports/{listingId}")
    ResponseEntity<ModerationResponses.Detail> detail(@PathVariable String listingId) {
        return detailOf(listingId(listingId));
    }

    @PostMapping("/listings/admin/listings/{id}/keep")
    ResponseEntity<ModerationResponses.Detail> keep(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        UUID listingId = listingId(id);
        moderation.keep(actor(jwt), listingId);
        return detailOf(listingId);
    }

    @PostMapping("/listings/admin/listings/{id}/remove")
    ResponseEntity<ModerationResponses.Detail> remove(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @RequestBody RemoveRequest body) {
        UUID listingId = listingId(id);
        ModerationInput.Checked input = ModerationInput.check(body == null ? null : body.reason(),
                body == null ? null : body.note(), "note");
        moderation.remove(actor(jwt), listingId, input.reason(), input.text());
        return detailOf(listingId);
    }

    @PostMapping("/listings/admin/listings/{id}/restore")
    ResponseEntity<ModerationResponses.Detail> restore(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        UUID listingId = listingId(id);
        moderation.restore(actor(jwt), listingId);
        return detailOf(listingId);
    }

    /** @param note optional note to the seller, 500 characters at most */
    record RemoveRequest(String reason, String note) {
    }

    private ResponseEntity<ModerationResponses.Detail> detailOf(UUID listingId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(moderation.detail(listingId));
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    /** @throws ListingNotFoundException a malformed id, answered like an unknown listing */
    static UUID listingId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ListingNotFoundException();
        }
    }
}
