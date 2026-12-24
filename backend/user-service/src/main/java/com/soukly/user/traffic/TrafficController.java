package com.soukly.user.traffic;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anonymous visit pings ({@code POST /api/traffic/pings} through the gateway, which limits them per IP). Public and
 * always {@code 204}: an invalid ping is ignored, so that the page never shows an error for it.
 */
@RestController
class TrafficController {

    private final TrafficService traffic;

    TrafficController(TrafficService traffic) {
        this.traffic = traffic;
    }

    @PostMapping("/traffic/pings")
    ResponseEntity<Void> ping(@RequestBody(required = false) PingRequest request) {
        if (request != null) {
            traffic.ping(request);
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
}
