package com.soukly.user.owner;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.common.stats.StatsPeriod;

/**
 * Figures of user-service for the owner dashboard ({@code GET /api/users/admin/stats?period=7d}): the owners of Soukly
 * only ({@code OWNER} role, checked by the security configuration).
 */
@RestController
class OwnerStatsController {

    private final OwnerStatsService stats;

    OwnerStatsController(OwnerStatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/users/admin/stats")
    ResponseEntity<OwnerStats> stats(@RequestParam(required = false) String period) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(stats.stats(StatsPeriod.ofParameter(period)));
    }
}
