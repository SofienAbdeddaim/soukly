package com.soukly.user.push;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

import com.soukly.common.event.ListingEvents;
import com.soukly.common.event.SocialEvents;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.TestPushSender;

/**
 * The three push notifications of MOB-06, from the events produced to the real topics: a listing that expires soon
 * (with its email, unchanged), a post published, a post failed or a network to connect again. In the language of the
 * account, to each of its devices, only for the types left on, with no personal data beyond the title of the listing.
 */
class PushNotificationTests extends IntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String TITLE = "Peugeot 208 Allure";
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-11T23:30:00Z");

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private UUID member;
    private UUID listing;

    @BeforeEach
    void memberWithTwoDevices() {
        member = createAccount("amira@example.tn", "Jasmin-de-Carthage-2026", "ACTIVE");
        listing = UUID.randomUUID();
        device(member, "phone-token", "ANDROID");
        device(member, "tablet-token", "IOS");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            fr | Votre annonce expire bientôt | « Peugeot 208 Allure » sera retirée le 12 décembre 2026. Remettez-la en ligne en un clic.
            ar | إعلانك سينتهي قريبًا | سيتم سحب «Peugeot 208 Allure» يوم 12 ديسمبر 2026. أعد نشره بنقرة واحدة.
            en | Your listing expires soon | "Peugeot 208 Allure" will be removed on December 12, 2026. Put it back online in one tap.""")
    void aListingThatExpiresSoonOpensMyListings(String lang, String title, String body) throws Exception {
        language(lang);

        sendListing(expiringSoon(UUID.randomUUID()));

        List<TestPushSender.Sent> sent = push.await(2, TIMEOUT);
        assertThat(sent).extracting(TestPushSender.Sent::token).containsExactlyInAnyOrder("phone-token",
                "tablet-token");
        assertThat(sent).allSatisfy(notification -> {
            assertThat(notification.message().title()).isEqualTo(title);
            assertThat(notification.message().body()).isEqualTo(body);
            assertThat(notification.message().data()).isEqualTo(Map.of("type", "listing-expiring", "path",
                    "/" + lang + "/account/listings"));
        });
        // The email is still sent
        assertThat(SMTP.awaitEmails(1, TIMEOUT.toMillis())).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            fr | FACEBOOK  | Annonce publiée sur Facebook  | « Peugeot 208 Allure » est en ligne sur votre Page Facebook.
            ar | INSTAGRAM | تم نشر إعلانك على إنستغرام | «Peugeot 208 Allure» منشور الآن على حسابك في إنستغرام.
            en | INSTAGRAM | Listing posted on Instagram   | "Peugeot 208 Allure" is now on your Instagram account.""")
    void aPublishedPostOpensTheListing(String lang, String network, String title, String body) throws Exception {
        language(lang);

        sendSocial(published(UUID.randomUUID(), network));

        List<TestPushSender.Sent> sent = push.await(2, TIMEOUT);
        assertThat(sent).hasSize(2).allSatisfy(notification -> {
            assertThat(notification.message().title()).isEqualTo(title);
            assertThat(notification.message().body()).isEqualTo(body);
            assertThat(notification.message().data()).isEqualTo(Map.of("type", "post-published", "path",
                    "/" + lang + "/listings/" + listing));
        });
        assertThat(SMTP.received()).isEmpty();
    }

    @Test
    void aFailedPostOpensMyNetworks() throws Exception {
        language("fr");

        sendSocial(failed(UUID.randomUUID(), "INSTAGRAM", "media-rejected"));

        List<TestPushSender.Sent> sent = push.await(2, TIMEOUT);
        assertThat(sent).hasSize(2).allSatisfy(notification -> {
            assertThat(notification.message().title()).isEqualTo("Publication sur Instagram impossible");
            assertThat(notification.message().body()).isEqualTo("« Peugeot 208 Allure » n'a pas pu être publiée "
                    + "sur votre compte Instagram. Voyez pourquoi dans Mes réseaux.");
            assertThat(notification.message().data()).isEqualTo(Map.of("type", "post-failed", "path",
                    "/fr/account/social"));
        });
    }

    @Test
    void aNetworkToReconnectSendsOneNotificationWithItsEmail() throws Exception {
        language("en");

        // The post refused for its token gives no notification of its own: the connection event tells the member
        sendSocial(failed(UUID.randomUUID(), "FACEBOOK", SocialEvents.REASON_NEEDS_RECONNECT));
        sendSocial(envelope(UUID.randomUUID(), SocialEvents.CONNECTION_NEEDS_RECONNECT,
                "{ \"network\": \"FACEBOOK\", \"accountName\": \"Sfax Auto\" }"));

        List<TestPushSender.Sent> sent = push.await(2, TIMEOUT);
        assertThat(sent).hasSize(2).allSatisfy(notification -> {
            assertThat(notification.message().title()).isEqualTo("Connect your Facebook Page again");
            assertThat(notification.message().body()).isEqualTo(
                    "Soukly can no longer post on your Facebook Page. It takes a minute to fix.")
                    // The name of the Page stays in the email
                    .doesNotContain("Sfax Auto");
            assertThat(notification.message().data()).isEqualTo(Map.of("type", "needs-reconnect", "path",
                    "/en/account/social"));
        });
        assertThat(SMTP.awaitEmails(1, TIMEOUT.toMillis())).hasSize(1);
    }

    @Test
    void aTypeTurnedOffSendsNothingButTheEmailStays() throws Exception {
        jdbc.update("INSERT INTO push_preferences VALUES (?, false, true, true, now())", member);

        sendListing(expiringSoon(UUID.randomUUID()));
        sendSocial(published(UUID.randomUUID(), "FACEBOOK"));

        List<TestPushSender.Sent> sent = push.await(2, TIMEOUT);
        assertThat(sent).extracting(notification -> notification.message().data().get("type"))
                .containsOnly("post-published");
        assertThat(SMTP.awaitEmails(1, TIMEOUT.toMillis())).hasSize(1);
        assertThat(push.sent()).hasSize(2);
    }

    @Test
    void theSameEventDeliveredTwiceNotifiesOnce() throws Exception {
        String event = published(UUID.randomUUID(), "FACEBOOK");

        sendSocial(event);
        sendSocial(event);
        // Same key, same partition: once the marker is sent, both deliveries were handled
        sendSocial(failed(UUID.randomUUID(), "FACEBOOK", "meta-324"));

        List<TestPushSender.Sent> sent = push.await(4, TIMEOUT);
        assertThat(sent).hasSize(4);
        assertThat(sent).filteredOn(notification -> "post-published".equals(notification.message().data()
                .get("type"))).hasSize(2);
    }

    @Test
    void aTokenThatFirebaseNoLongerKnowsIsForgotten() throws Exception {
        push.answer("phone-token", PushSender.Result.TOKEN_INVALID);
        push.answer("tablet-token", PushSender.Result.FAILED);
        device(member, "new-phone-token", "ANDROID");

        sendSocial(published(UUID.randomUUID(), "INSTAGRAM"));

        assertThat(push.await(1, TIMEOUT)).extracting(TestPushSender.Sent::token).containsExactly("new-phone-token");
        assertThat(jdbc.queryForList("SELECT token FROM push_devices WHERE user_id = ? ORDER BY token", String.class,
                member)).containsExactly("new-phone-token", "tablet-token");
    }

    @Test
    void aDeletedAccountIsNotNotified() throws Exception {
        jdbc.update("UPDATE users SET status = 'DELETED', deleted_at = now(), deleted_email = email, email = NULL "
                + "WHERE id = ?", member);
        UUID other = createAccount("sami@example.tn", "Jasmin-de-Carthage-2026", "ACTIVE");
        device(other, "sami-token", "ANDROID");

        sendSocial(published(UUID.randomUUID(), "FACEBOOK"));
        kafka.send(SocialEvents.TOPIC, member.toString(), envelopeOf(other, UUID.randomUUID(),
                SocialEvents.POST_PUBLISHED, data("FACEBOOK", null))).get();

        assertThat(push.await(1, TIMEOUT)).extracting(TestPushSender.Sent::token).containsExactly("sami-token");
    }

    private void language(String lang) {
        jdbc.update("UPDATE users SET preferred_language = ? WHERE id = ?", lang, member);
    }

    private void device(UUID owner, String token, String platform) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO push_devices (id, user_id, token, platform, created_at, last_seen_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), owner, token, platform, now, now);
    }

    private void sendListing(String value) throws Exception {
        kafka.send(ListingEvents.TOPIC, listing.toString(), value).get();
    }

    private void sendSocial(String value) throws Exception {
        kafka.send(SocialEvents.TOPIC, member.toString(), value).get();
    }

    private String expiringSoon(UUID eventId) {
        return """
                { "eventId": "%s", "type": "%s", "schemaVersion": 1, "occurredAt": "%s", "listingId": "%s",
                  "ownerId": "%s", "data": { "title": "%s", "expiresAt": "%s" } }"""
                .formatted(eventId, ListingEvents.EXPIRING_SOON, Instant.now(), listing, member, TITLE, EXPIRES_AT);
    }

    private String published(UUID eventId, String network) {
        return envelope(eventId, SocialEvents.POST_PUBLISHED, data(network, null));
    }

    private String failed(UUID eventId, String network, String reason) {
        return envelope(eventId, SocialEvents.POST_FAILED, data(network, reason));
    }

    private String data(String network, String reason) {
        return "{ \"listingId\": \"" + listing + "\", \"network\": \"" + network + "\", \"title\": \"" + TITLE + "\""
                + (reason == null ? "" : ", \"reason\": \"" + reason + "\"") + " }";
    }

    private String envelope(UUID eventId, String type, String data) {
        return envelopeOf(member, eventId, type, data);
    }

    private static String envelopeOf(UUID userId, UUID eventId, String type, String data) {
        return """
                { "eventId": "%s", "type": "%s", "schemaVersion": 1, "occurredAt": "%s", "userId": "%s",
                  "data": %s }""".formatted(eventId, type, Instant.now(), userId, data);
    }
}
