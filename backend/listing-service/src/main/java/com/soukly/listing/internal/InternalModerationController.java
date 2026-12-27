package com.soukly.listing.internal;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.listing.moderation.ModerationService;

/**
 * Listings waiting for a decision of the owners (ADM-01), read by user-service for its daily email to the owners: a
 * count only. Never routed by the gateway, and protected by {@link InternalTokenFilter}.
 */
@RestController
class InternalModerationController {

    private final ModerationService moderation;

    InternalModerationController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @GetMapping("/internal/moderation/open-count")
    ResponseEntity<Count> openCount() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Count(moderation.openCount()));
    }

    record Count(long count) {
    }
}
