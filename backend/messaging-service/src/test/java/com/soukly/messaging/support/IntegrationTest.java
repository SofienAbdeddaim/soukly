package com.soukly.messaging.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base of the integration tests: one Spring context for every class and a PostgreSQL container (Testcontainers)
 * migrated by Flyway. Access tokens are validated against the simulated JWKS of {@link TestJwks}; listing-service and
 * user-service are the fakes of {@link TestServices}; the message events go to a Redpanda container ({@link TestRedpanda}). Tests use new member ids each time instead of resetting the
 * database; the clock moves only when a test advances it ({@link MutableClock}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresContainerConfig.class, IntegrationTest.ClockConfig.class })
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MutableClock clock;

    @BeforeEach
    void resetClock() {
        clock.reset();
        TestServices.listingsDown(false);
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("soukly.messaging.jwt.jwk-set-uri", TestJwks::uri);
        registry.add("soukly.messaging.listing-service.base-url", TestServices::baseUrl);
        registry.add("soukly.messaging.user-service.base-url", TestServices::baseUrl);
        registry.add("soukly.messaging.internal-api-token", () -> TestServices.INTERNAL_TOKEN);
        registry.add("spring.kafka.bootstrap-servers", TestRedpanda::bootstrapServers);
        registry.add("soukly.messaging.outbox.relay-initial-delay", () -> "PT0S");
        registry.add("soukly.messaging.outbox.relay-interval", () -> "PT0.2S");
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
