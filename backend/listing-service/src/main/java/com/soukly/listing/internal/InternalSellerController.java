package com.soukly.listing.internal;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Online listings of a seller, read by user-service before it sends a "Verified pro" badge request to the owners
 * (PRO-01). Never routed by the gateway, and protected by {@link InternalTokenFilter}.
 */
@RestController
class InternalSellerController {

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    InternalSellerController(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** {@code 0} for an unknown seller. */
    @GetMapping("/internal/sellers/{id}/published-count")
    ResponseEntity<Count> publishedCount(@PathVariable UUID id) {
        Long count = jdbc.queryForObject("""
                SELECT count(*) FROM listings WHERE owner_id = :owner AND status = 'PUBLISHED' AND expires_at > :now
                """, Map.of("owner", id, "now", Timestamp.from(clock.instant())), Long.class);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Count(count == null ? 0 : count));
    }

    record Count(long count) {
    }
}
