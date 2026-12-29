package com.soukly.user.support;

import java.sql.Timestamp;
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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.soukly.common.event.ListingEvents;
import com.soukly.common.event.MessageEvents;
import com.soukly.common.event.SocialEvents;

/**
 * Base of the integration tests: one Spring context for every class, a PostgreSQL container (Testcontainers), an
 * in-memory SMTP server (GreenMail), JWT keys generated for the run (active {@code k2}, previous {@code k1}), a
 * Redpanda container for the listing and user events ({@link TestRedpanda}), a push provider that records the
 * notifications ({@link TestPushSender}, MOB-06), a one-time code provider ({@link TestOtpSender}, VER-01), the WhatsApp link ({@link TestWhatsAppLink}) and a
 * clock that tests can move. Each test starts with empty tables, an empty mailbox and the clock at the real time.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({ PostgresContainerConfig.class, IntegrationTest.ClockConfig.class, IntegrationTest.TopicsConfig.class,
        IntegrationTest.PushConfig.class })
public abstract class IntegrationTest {

    protected static final TestSmtpServer SMTP = new TestSmtpServer();
    protected static final String FRONT_ORIGIN = "http://localhost:4200";
    /**
     * Origin of the mobile app on iOS (MOB-03), allowed like on the VM. The Android one, {@code https://localhost},
     * is a default mobile origin left out of the allowed origins, so it never gets the native flow.
     */
    protected static final String APP_ORIGIN = "capacitor://localhost";
    /** Shared token of the service-to-service calls (CATA-03), generated for the run. */
    protected static final String INTERNAL_TOKEN = "test-" + UUID.randomUUID();

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected MutableClock clock;

    @Autowired
    protected TestPushSender push;

    @Autowired
    protected TestOtpSender otp;

    @Autowired
    protected TestWhatsAppLink whatsappLink;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void testProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mail.host", () -> TestSmtpServer.HOST);
        registry.add("spring.mail.port", SMTP::port);
        registry.add("soukly.user.jwt.key-id", () -> TestKeys.ACTIVE_KID);
        registry.add("soukly.user.jwt.private-key-path", TestKeys.ACTIVE_PRIVATE_PEM::toString);
        registry.add("soukly.user.jwt.previous-key-id", () -> TestKeys.PREVIOUS_KID);
        registry.add("soukly.user.jwt.previous-public-key-path", TestKeys.PREVIOUS_PUBLIC_PEM::toString);
        registry.add("soukly.user.session.allowed-origins", () -> FRONT_ORIGIN + "," + APP_ORIGIN);
        registry.add("spring.kafka.bootstrap-servers", TestRedpanda::bootstrapServers);
        registry.add("soukly.user.listing-events.retry-interval", () -> "100ms");
        registry.add("soukly.user.internal-api.token", () -> INTERNAL_TOKEN);
        // Owner dashboard: written in another case, as OWNER_EMAILS may be
        registry.add("soukly.user.owner.emails", () -> " Owner@Soukly.test ,other-owner@soukly.test");
        registry.add("soukly.user.traffic.purge-cron", () -> "-");
        registry.add("soukly.user.owner.moderation-digest-cron", () -> "-");
        // Run by the tests only
        registry.add("soukly.user.outbox.relay-initial-delay", () -> "P1D");
        registry.add("soukly.user.outbox.purge-interval", () -> "P1D");
        registry.add("soukly.user.account-purge-cron", () -> "-");
        registry.add("soukly.user.session.purge-cron", () -> "-");
        registry.add("soukly.user.otp.purge-cron", () -> "-");
        // Off by default (verification is optional); on here, so that the badge rule of VER-01 stays tested
        registry.add("soukly.user.pro.require-verified-phone", () -> "true");
        registry.add("soukly.user.moderation.reinstate-cron", () -> "-");
        registry.add("soukly.user.contact.purge-cron", () -> "-");
        // The tests run the job of the unread message emails themselves
        registry.add("soukly.user.message-emails.check-interval", () -> "P1D");
    }

    @BeforeEach
    void resetState() throws Exception {
        SMTP.ensureRunning();
        SMTP.purge();
        clock.reset();
        push.reset();
        otp.reset();
        whatsappLink.reset();
        jdbc.execute("TRUNCATE users, login_throttle, processed_events, outbox_events, traffic_devices, traffic_visits, contact_requests CASCADE");
    }

    /** Email of an owner of Soukly in the tests, who sees the owner dashboard. */
    protected static final String OWNER_EMAIL = "owner@soukly.test";

    /** Inserts an account directly, {@code ACTIVE} or {@code PENDING_VERIFICATION}, and returns its id. */
    protected UUID createAccount(String email, String password, String status) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO users (id, email, password_hash, display_name, phone_e164, preferred_language, status,
                    terms_accepted_at, email_verified_at, created_at, updated_at)
                VALUES (?, ?, ?, 'Amira Ben Salah', '+21620123456', 'ar', ?, ?, ?, ?, ?)""",
                id, email, passwordEncoder.encode(password), status, now,
                "ACTIVE".equals(status) ? now : null, now, now);
        return id;
    }

    /** The topics of listing-service, social-publisher and messaging-service, which create them outside the tests. */
    @TestConfiguration(proxyBeanMethods = false)
    static class TopicsConfig {

        @Bean
        NewTopic listingEventsTopic() {
            return TopicBuilder.name(ListingEvents.TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic listingEventsDlqTopic() {
            return TopicBuilder.name(ListingEvents.DLQ_TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic socialEventsTopic() {
            return TopicBuilder.name(SocialEvents.TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic socialEventsDlqTopic() {
            return TopicBuilder.name(SocialEvents.DLQ_TOPIC).partitions(1).replicas(1).build();
        }

        @Bean
        NewTopic messageEventsTopic() {
            return TopicBuilder.name(MessageEvents.TOPIC).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic messageEventsDlqTopic() {
            return TopicBuilder.name(MessageEvents.DLQ_TOPIC).partitions(1).replicas(1).build();
        }
    }

    /** Firebase Cloud Messaging is never called by the tests. */
    @TestConfiguration(proxyBeanMethods = false)
    static class PushConfig {

        @Bean
        @Primary
        TestPushSender testPushSender() {
            return new TestPushSender();
        }

        /** WhatsApp and the SMS provider are never called by the tests (VER-01). */
        @Bean
        @Primary
        TestOtpSender testOtpSender() {
            return new TestOtpSender();
        }

        /** The WhatsApp link (VER-01) is on, and its replies are recorded, never sent. */
        @Bean
        @Primary
        TestWhatsAppLink testWhatsAppLink() {
            return new TestWhatsAppLink();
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
