package com.soukly.user.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.soukly.user.support.MutableClock;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link FcmPushSender} against a local HTTP server that plays Google: the OAuth 2.0 token endpoint and the FCM HTTP
 * v1 send endpoint. The real Firebase is never called.
 */
@ExtendWith(OutputCaptureExtension.class)
class FcmPushSenderTest {

    private static final String DEVICE = "device-token-123";
    private static final PushMessage MESSAGE = new PushMessage("Annonce publiée sur Facebook",
            "« Peugeot 208 » est en ligne.", Map.of("type", "post-published", "path", "/fr/listings/42"));

    private final JsonMapper json = JsonMapper.builder().build();
    private final List<String> assertions = new CopyOnWriteArrayList<>();
    private final List<Request> sends = new CopyOnWriteArrayList<>();
    private final AtomicReference<Answer> next = new AtomicReference<>();

    private record Request(String authorization, String body) {
    }

    private record Answer(int status, String body) {
    }

    @TempDir
    Path dir;

    private HttpServer server;
    private KeyPair keys;
    private Path credentials;

    @BeforeEach
    void google() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/token", exchange -> {
            String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            for (String pair : form.split("&")) {
                if (pair.startsWith("assertion=")) {
                    assertions.add(URLDecoder.decode(pair.substring(10), StandardCharsets.UTF_8));
                }
            }
            reply(exchange, 200, "{\"access_token\": \"access-" + assertions.size()
                    + "\", \"expires_in\": 3599, \"token_type\": \"Bearer\"}");
        });
        server.createContext("/v1/projects/soukly-test/messages:send", exchange -> {
            sends.add(new Request(exchange.getRequestHeaders().getFirst("Authorization"),
                    new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            Answer answer = next.getAndSet(null);
            reply(exchange, answer == null ? 200 : answer.status(),
                    answer == null ? "{\"name\": \"projects/soukly-test/messages/1\"}" : answer.body());
        });
        server.start();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        credentials = dir.resolve("service-account.json");
        Files.writeString(credentials, json.writeValueAsString(Map.of(
                "type", "service_account",
                "project_id", "soukly-test",
                "private_key_id", "key-1",
                "private_key", "-----BEGIN PRIVATE KEY-----\n"
                        + Base64.getMimeEncoder().encodeToString(keys.getPrivate().getEncoded())
                        + "\n-----END PRIVATE KEY-----\n",
                "client_email", "push@soukly-test.iam.gserviceaccount.com",
                "token_uri", origin() + "/token")));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void aNotificationIsSentWithAnAccessTokenOfTheServiceAccount() throws Exception {
        FcmPushSender sender = sender(Clock.systemUTC());

        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.SENT);

        SignedJWT assertion = SignedJWT.parse(assertions.getFirst());
        assertThat(assertion.verify(new RSASSAVerifier((RSAPublicKey) keys.getPublic()))).isTrue();
        assertThat(assertion.getHeader().getKeyID()).isEqualTo("key-1");
        assertThat(assertion.getJWTClaimsSet().getIssuer()).isEqualTo("push@soukly-test.iam.gserviceaccount.com");
        assertThat(assertion.getJWTClaimsSet().getAudience()).containsExactly(origin() + "/token");
        assertThat(assertion.getJWTClaimsSet().getStringClaim("scope"))
                .isEqualTo("https://www.googleapis.com/auth/firebase.messaging");

        Request send = sends.getFirst();
        assertThat(send.authorization()).isEqualTo("Bearer access-1");
        JsonNode message = json.readTree(send.body()).get("message");
        assertThat(message.get("fid").asString()).isEqualTo(DEVICE);
        assertThat(message.has("token")).isFalse();
        assertThat(message.get("notification").get("title").asString()).isEqualTo("Annonce publiée sur Facebook");
        assertThat(message.get("notification").get("body").asString()).isEqualTo("« Peugeot 208 » est en ligne.");
        assertThat(message.get("data").get("path").asString()).isEqualTo("/fr/listings/42");
        assertThat(message.get("data").get("type").asString()).isEqualTo("post-published");
        assertThat(message.get("apns").get("payload").get("aps").get("sound").asString()).isEqualTo("default");
    }

    @Test
    void theAccessTokenIsKeptUntilShortlyBeforeItExpires() {
        MutableClock clock = new MutableClock();
        FcmPushSender sender = sender(clock);

        sender.send(DEVICE, MESSAGE);
        clock.advance(Duration.ofMinutes(50));
        sender.send(DEVICE, MESSAGE);
        assertThat(assertions).hasSize(1);

        clock.advance(Duration.ofMinutes(6));
        sender.send(DEVICE, MESSAGE);
        assertThat(assertions).hasSize(2);
        assertThat(sends.getLast().authorization()).isEqualTo("Bearer access-2");
    }

    @Test
    void anUnregisteredTokenIsInvalid() {
        FcmPushSender sender = sender(Clock.systemUTC());
        next.set(new Answer(404, error(404, "NOT_FOUND", "Requested entity was not found.", "UNREGISTERED")));

        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.TOKEN_INVALID);
    }

    @Test
    void aMalformedTokenIsInvalidButAnotherInvalidArgumentIsNot() {
        FcmPushSender sender = sender(Clock.systemUTC());
        next.set(new Answer(400, error(400, "INVALID_ARGUMENT",
                "The registration token is not a valid FCM registration token", "INVALID_ARGUMENT")));
        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.TOKEN_INVALID);

        next.set(new Answer(400, error(400, "INVALID_ARGUMENT", "Invalid value at 'message.data'",
                "INVALID_ARGUMENT")));
        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.FAILED);
    }

    @Test
    void anUnavailableServiceKeepsTheTokenAndLogsNoSecret(CapturedOutput output) {
        FcmPushSender sender = sender(Clock.systemUTC());
        next.set(new Answer(503, error(503, "UNAVAILABLE", "The service is currently unavailable.", "UNAVAILABLE")));

        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        assertThat(output.getAll()).contains("HTTP 503 UNAVAILABLE").doesNotContain(DEVICE, "access-1",
                "Peugeot");
    }

    @Test
    void anAccessTokenRefusedIsAskedAgain() {
        FcmPushSender sender = sender(Clock.systemUTC());
        next.set(new Answer(401, error(401, "UNAUTHENTICATED", "Request had invalid authentication credentials.",
                null)));

        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.FAILED);
        assertThat(sender.send(DEVICE, MESSAGE)).isEqualTo(PushSender.Result.SENT);
        assertThat(assertions).hasSize(2);
    }

    @Test
    void aFileThatIsNotAServiceAccountKeyIsRefusedAtStart() throws IOException {
        Path other = dir.resolve("google-services.json");
        Files.writeString(other, "{\"project_info\": {\"project_id\": \"soukly-test\"}}");

        assertThatThrownBy(() -> FcmCredentials.read(other, json)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not the key of a service account");
    }

    private FcmPushSender sender(Clock clock) {
        PushProperties properties = new PushProperties(credentials, URI.create(origin()), Duration.ofSeconds(2),
                Duration.ofSeconds(2), 10);
        return new FcmPushSender(FcmCredentials.read(credentials, json), properties, json, clock);
    }

    private String origin() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static String error(int code, String status, String message, String errorCode) {
        String details = errorCode == null ? "[]"
                : "[{\"@type\": \"type.googleapis.com/google.firebase.fcm.v1.FcmError\", \"errorCode\": \""
                        + errorCode + "\"}]";
        return "{\"error\": {\"code\": " + code + ", \"message\": \"" + message + "\", \"status\": \"" + status
                + "\", \"details\": " + details + "}}";
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
