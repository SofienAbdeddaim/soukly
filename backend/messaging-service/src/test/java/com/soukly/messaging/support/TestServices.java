package com.soukly.messaging.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Simulated internal endpoints of listing-service ({@code /internal/listings/{id}/summary}) and user-service
 * ({@code /internal/users/{id}/public-profile}) on one local HTTP server, behind {@link #INTERNAL_TOKEN}. A listing or
 * member a test did not declare is unknown ({@code 404}).
 */
public final class TestServices {

    /** The shared X-Internal-Token messaging-service must send. */
    public static final String INTERNAL_TOKEN = "test-internal-token";

    private static final Pattern SUMMARY = Pattern.compile("/internal/listings/([0-9a-f-]{36})/summary");
    private static final Pattern PROFILE = Pattern.compile("/internal/users/([0-9a-f-]{36})/public-profile");
    private static final Map<UUID, String> LISTINGS = new ConcurrentHashMap<>();
    private static final Map<UUID, String> NAMES = new ConcurrentHashMap<>();
    private static final Map<UUID, String> PHOTOS = new ConcurrentHashMap<>();
    private static final AtomicBoolean LISTINGS_DOWN = new AtomicBoolean();
    private static final HttpServer SERVER = start();

    private TestServices() {
    }

    public static String baseUrl() {
        return "http://127.0.0.1:" + SERVER.getAddress().getPort();
    }

    /** Declares a listing of {@code sellerId}, with a fixed price and a cover. */
    public static UUID listing(UUID sellerId, String status, boolean online) {
        return listing(UUID.randomUUID(), sellerId, status, online, "Peugeot 208 diesel");
    }

    /** Declares or changes a listing (CHAT-05: what the listing events announce). */
    public static UUID listing(UUID id, UUID sellerId, String status, boolean online, String title) {
        LISTINGS.put(id, """
                {"id":"%s","sellerId":"%s","status":"%s","title":"%s","priceMode":"FIXED",
                 "price":32000,"thumbnailUrl":"https://photos.example.test/listings/%s/cover-400.webp","online":%s}
                """.formatted(id, sellerId, status, title, id, online));
        return id;
    }

    public static UUID onlineListing(UUID sellerId) {
        return listing(sellerId, "PUBLISHED", true);
    }

    /** The listing is erased from listing-service: its summary answers {@code 404}. */
    public static void forgetListing(UUID id) {
        LISTINGS.remove(id);
    }

    /** Declares an active member with this display name. */
    public static UUID member(String displayName) {
        UUID id = UUID.randomUUID();
        NAMES.put(id, displayName);
        return id;
    }

    /** Declares an active pro member whose open shop has this logo. */
    public static UUID pro(String displayName, String logoUrl) {
        UUID id = member(displayName);
        PHOTOS.put(id, logoUrl);
        return id;
    }

    /** While true, listing-service answers {@code 500}. */
    public static void listingsDown(boolean down) {
        LISTINGS_DOWN.set(down);
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/internal/", TestServices::handle);
            server.setExecutor(null);
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        if (!INTERNAL_TOKEN.equals(exchange.getRequestHeaders().getFirst("X-Internal-Token"))) {
            send(exchange, 401, "{}");
            return;
        }
        String path = exchange.getRequestURI().getPath();
        Matcher summary = SUMMARY.matcher(path);
        if (summary.matches()) {
            if (LISTINGS_DOWN.get()) {
                send(exchange, 500, "{}");
                return;
            }
            String body = LISTINGS.get(UUID.fromString(summary.group(1)));
            send(exchange, body == null ? 404 : 200, body == null ? "{}" : body);
            return;
        }
        Matcher profile = PROFILE.matcher(path);
        if (profile.matches()) {
            UUID id = UUID.fromString(profile.group(1));
            String name = NAMES.get(id);
            String photo = PHOTOS.get(id);
            send(exchange, name == null ? 404 : 200, name == null ? "{}"
                    : "{\"displayName\":\"" + name + "\",\"memberSince\":\"2026-03\",\"photoUrl\":"
                            + (photo == null ? "null" : "\"" + photo + "\"") + "}");
            return;
        }
        send(exchange, 404, "{}");
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
