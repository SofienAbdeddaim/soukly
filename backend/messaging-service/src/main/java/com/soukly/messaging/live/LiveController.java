package com.soukly.messaging.live;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * {@code GET /conversations/stream} (CHAT-02): Server-Sent Events of the caller's conversations while a page of the
 * site or the app is open. The access token goes in {@code Authorization}, like every other call: the front end reads
 * the stream with {@code fetch}, not {@code EventSource}, which cannot send it. The token is checked when the stream
 * opens; the stream ends after {@code soukly.messaging.live.stream-timeout} and the client opens a new one, with a
 * fresh token.
 */
@RestController
class LiveController {

    private final LiveStreams streams;

    LiveController(LiveStreams streams) {
        this.streams = streams;
    }

    @GetMapping(path = "/conversations/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> stream(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok()
                // no-transform: the edge Caddy does not compress the stream (it flushes it as it comes)
                .cacheControl(CacheControl.noStore().noTransform())
                // nginx-style proxies: never buffer the stream
                .header("X-Accel-Buffering", "no")
                .body(streams.open(UUID.fromString(jwt.getSubject())));
    }
}
