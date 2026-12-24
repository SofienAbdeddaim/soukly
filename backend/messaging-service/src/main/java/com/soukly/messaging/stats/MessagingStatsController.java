package com.soukly.messaging.stats;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.common.stats.StatsPeriod;

/**
 * Figures of messaging-service for the owner dashboard ({@code GET /api/conversations/admin/stats?period=7d}): the
 * owners of Soukly only ({@code OWNER} role, checked by the security configuration).
 */
@RestController
class MessagingStatsController {

    private final MessagingStatsService stats;

    MessagingStatsController(MessagingStatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/conversations/admin/stats")
    ResponseEntity<MessagingStats> stats(@RequestParam(required = false) String period) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(stats.stats(StatsPeriod.ofParameter(period)));
    }
}
