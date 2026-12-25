package com.soukly.social.support;

import java.util.Base64;
import java.util.UUID;

import org.apache.kafka.clients.admin.NewTopic;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.soukly.common.event.ListingEvents;
import com.soukly.common.event.UserEvents;

/**
 * Base of the integration tests: one Spring context for every class, a PostgreSQL container (Testcontainers) migrated
 * by Flyway and a Redpanda container for the user events ({@link TestRedpanda}). Access tokens are validated against
 * the simulated JWKS of {@link TestJwks}, the Graph API of Meta is the fake of {@link TestGraph} and Instagram the fake
 * of {@link TestInstagram}: tests never call the real ones. The referentials of listing-service are those of
 * {@link TestReferentials}, the photos are in the Garage of {@link TestGarage}. Tests use a new account id each time instead of resetting
 * the database.
 *
 * <p>The housekeeping, token refresh, publishing and outbox relay tasks never run on their own; the clock moves only
 * when a test advances it ({@link MutableClock}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresContainerConfig.class, IntegrationTest.ClockConfig.class, IntegrationTest.TopicsConfig.class })
public abstract class IntegrationTest {

    /** A test key: 32 bytes in base64, never used outside the tests. */
    public static final String ENCRYPTION_KEY = Base64.getEncoder().encodeToString(new byte[] {
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30,
        31, 32 });

    public static final String FRONT_BASE_URL = "https://soukly.example.test";

    /** The Soukly account of Soukly's own Page and Instagram account (SOC-07). */
    public static final UUID HOUSE_USER = UUID.fromString("0f0f0f0f-5a5a-4c4c-8d8d-000000000007");

    /** Public URL of the bucket of the photos: the photo URLs of the events start with it. */
    public static final String PHOTO_BASE_URL = "https://photos.example.test";

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("soukly.social.jwt.jwk-set-uri", TestJwks::uri);
        // The spacing of a seller's posts (PRO-02) has its own test, PostPacingTests: the other tests publish
        // several listings of one seller in a row
        registry.add("soukly.social.posts.pacing.per-seller", () -> "0s");
        registry.add("spring.kafka.bootstrap-servers", TestRedpanda::bootstrapServers);
        registry.add("soukly.social.token-encryption.key", () -> ENCRYPTION_KEY);
        registry.add("soukly.social.facebook.app-id", () -> TestGraph.APP_ID);
        registry.add("soukly.social.facebook.app-secret", () -> TestGraph.APP_SECRET);
        registry.add("soukly.social.facebook.graph-version", () -> TestGraph.VERSION);
        registry.add("soukly.social.facebook.graph-base-url", TestGraph::baseUrl);
        registry.add("soukly.social.facebook.dialog-base-url", () -> "https://www.facebook.example.test");
        registry.add("soukly.social.facebook.front-base-url", () -> FRONT_BASE_URL);
        registry.add("soukly.social.facebook.login-config-id", () -> TestGraph.LOGIN_CONFIG_ID);
        registry.add("soukly.social.instagram.app-id", () -> TestInstagram.APP_ID);
        registry.add("soukly.social.instagram.app-secret", () -> TestInstagram.APP_SECRET);
        registry.add("soukly.social.instagram.graph-version", () -> TestInstagram.VERSION);
        registry.add("soukly.social.instagram.graph-base-url", TestInstagram::baseUrl);
        registry.add("soukly.social.instagram.dialog-base-url", () -> "https://www.facebook.example.test");
        registry.add("soukly.social.instagram.login-config-id", () -> TestInstagram.LOGIN_CONFIG_ID);
        registry.add("soukly.social.instagram.front-base-url", () -> FRONT_BASE_URL);
        registry.add("soukly.social.listing-service.base-url", TestReferentials::baseUrl);
        registry.add("soukly.social.listing-service.internal-api-token", () -> TestReferentials.INTERNAL_TOKEN);
        registry.add("soukly.social.storage.endpoint", TestGarage::endpoint);
        registry.add("soukly.social.storage.region", () -> TestGarage.REGION);
        registry.add("soukly.social.storage.bucket", () -> TestGarage.BUCKET);
        registry.add("soukly.social.storage.access-key", () -> TestGarage.ACCESS_KEY);
        registry.add("soukly.social.storage.secret-key", () -> TestGarage.SECRET_KEY);
        registry.add("soukly.social.photos.public-base-url", () -> PHOTO_BASE_URL);
        registry.add("soukly.social.house.user-id", HOUSE_USER::toString);
        // The clock goes back to the same instant every test: the calls of a minute add up across the tests
        registry.add("soukly.social.house.calls-per-minute", () -> "10000");
        // Run by the tests only
        registry.add("soukly.social.facebook.purge-initial-delay", () -> "P1D");
        registry.add("soukly.social.posts.facebook.publish-initial-delay", () -> "P1D");
        registry.add("soukly.social.posts.instagram.publish-initial-delay", () -> "P1D");
        registry.add("soukly.social.posts.instagram.status-interval", () -> "10ms");
        registry.add("soukly.social.events.retry-interval", () -> "100ms");
        registry.add("soukly.social.outbox.relay-initial-delay", () -> "P1D");
        registry.add("soukly.social.outbox.purge-interval", () -> "P1D");
        // The pace per Page is kept (30 s, on the clock of the tests); the calls per minute are tested on their own
        registry.add("soukly.social.posts.facebook.calls-per-minute", () -> "100000");
        registry.add("soukly.social.posts.facebook.delete-retry-interval", () -> "10ms");
    }

    /** The topics of user-service and listing-service, which create them outside the tests. */
    @TestConfiguration(proxyBeanMethods = false)
    static class TopicsConfig {

        @Bean
        NewTopic userEventsTopic() {
            return TopicBuilder.name(UserEvents.TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic userEventsDlqTopic() {
            return TopicBuilder.name(UserEvents.DLQ_TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic listingEventsTopic() {
            return TopicBuilder.name(ListingEvents.TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic listingEventsDlqTopic() {
            return TopicBuilder.name(ListingEvents.DLQ_TOPIC).partitions(1).replicas(1).build();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfig {

        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }
}
