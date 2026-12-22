package com.soukly.listing.view;

import java.util.Optional;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /listings/{id}/views}, {@code POST /api/listings/{id}/views} at the gateway: the page of a listing was
 * opened. Public: a member is known by the sub of the token, anyone else by {@code X-Visitor-Id}, a random UUID that
 * the browser keeps. Always {@code 204}, counted or not, so that it tells nothing about the listing. A {@code POST},
 * so that crawlers and link previews, which only read the page, are not counted.
 */
@RestController
class ViewController {

    static final String VISITOR_HEADER = "X-Visitor-Id";

    private final ViewService views;

    ViewController(ViewService views) {
        this.views = views;
    }

    @PostMapping("/listings/{id}/views")
    ResponseEntity<Void> view(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @RequestHeader(name = VISITOR_HEADER, required = false) String visitor) {
        Optional<UUID> listingId = uuid(id);
        Optional<UUID> visitorId = jwt != null ? uuid(jwt.getSubject()) : uuid(visitor);
        if (listingId.isPresent() && visitorId.isPresent()) {
            views.record(listingId.get(), visitorId.get());
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static Optional<UUID> uuid(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
