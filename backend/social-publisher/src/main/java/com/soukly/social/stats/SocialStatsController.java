package com.soukly.social.stats;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.common.stats.StatsPeriod;

/**
 * Figures of social-publisher for the owner dashboard ({@code GET /api/social/admin/stats?period=7d}): the
 * owners of Soukly only ({@code OWNER} role, checked by the security configuration).
 */
@RestController
class SocialStatsController {

    private final SocialStatsService stats;

    SocialStatsController(SocialStatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/social/admin/stats")
    ResponseEntity<SocialStats> stats(@RequestParam(required = false) String period) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(stats.stats(StatsPeriod.ofParameter(period)));
    }
}
