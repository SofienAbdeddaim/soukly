package com.soukly.messaging.live;

import java.io.IOException;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The open streams of {@code GET /conversations/stream}, per member, in memory (CHAT-02). One instance of the service
 * runs per environment, so every stream of a member is here; with several instances, a broker fan-out would be
 * needed. Writing to a stream that the client left drops it. Event data is never logged.
 */
@Component
public class LiveStreams implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(LiveStreams.class);

    private final Map<UUID, Deque<SseEmitter>> streams = new ConcurrentHashMap<>();
    private final LiveProperties properties;
    private volatile boolean running;

    LiveStreams(LiveProperties properties) {
        this.properties = properties;
    }

    /** A new stream for {@code userId}, which starts with a {@code ready} event; the oldest beyond the limit closes. */
    SseEmitter open(UUID userId) {
        SseEmitter emitter = new SseEmitter(properties.streamTimeout().toMillis());
        Deque<SseEmitter> own = streams.computeIfAbsent(userId, id -> new ConcurrentLinkedDeque<>());
        own.addLast(emitter);
        Runnable remove = () -> remove(userId, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(() -> {
            remove.run();
            emitter.complete();
        });
        emitter.onError(error -> remove.run());
        while (own.size() > properties.maxStreamsPerUser()) {
            SseEmitter oldest = own.pollFirst();
            if (oldest != null) {
                oldest.complete();
            }
        }
        try {
            emitter.send(SseEmitter.event().name("ready").data("{}", MediaType.APPLICATION_JSON)
                    .reconnectTime(properties.heartbeatInterval().toMillis()));
        } catch (IOException | IllegalStateException e) {
            remove.run();
        }
        return emitter;
    }

    /** Writes {@code event} to every open stream of {@code userId}; nothing when the member has none. */
    public void send(UUID userId, LiveEvent event) {
        Deque<SseEmitter> own = streams.get(userId);
        if (own == null) {
            return;
        }
        for (SseEmitter emitter : List.copyOf(own)) {
            try {
                emitter.send(SseEmitter.event().name(event.name()).data(event, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException e) {
                remove(userId, emitter);
                emitter.completeWithError(e);
            }
        }
    }

    /** Keeps the connections of the phones and the proxies open: an SSE comment every heartbeat interval. */
    @Scheduled(fixedRateString = "${soukly.messaging.live.heartbeat-interval:20s}",
            initialDelayString = "${soukly.messaging.live.heartbeat-interval:20s}")
    void heartbeat() {
        streams.forEach((userId, own) -> {
            for (SseEmitter emitter : List.copyOf(own)) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException e) {
                    remove(userId, emitter);
                    emitter.completeWithError(e);
                }
            }
        });
    }

    /** Streams of {@code userId} open now. */
    public int streamsOf(UUID userId) {
        Deque<SseEmitter> own = streams.get(userId);
        return own == null ? 0 : own.size();
    }

    /** Streams open now, all members together (for the logs). */
    int openStreams() {
        return streams.values().stream().mapToInt(Deque::size).sum();
    }

    @Override
    public void start() {
        running = true;
    }

    /**
     * On shutdown, closes every stream before the web server waits for the open requests (graceful shutdown), which
     * would otherwise wait for the streams until its timeout. Clients reconnect to the new instance.
     */
    @Override
    public void stop() {
        running = false;
        streams.values().forEach(own -> List.copyOf(own).forEach(SseEmitter::complete));
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Stops first, before the graceful shutdown of the web server. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    private void remove(UUID userId, SseEmitter emitter) {
        streams.computeIfPresent(userId, (id, own) -> {
            own.remove(emitter);
            return own.isEmpty() ? null : own;
        });
        log.debug("Stream closed, {} open", openStreams());
    }
}
