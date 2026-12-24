package com.soukly.user.message;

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

import com.soukly.common.event.MessageEvents;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.TestPushSender;
import com.soukly.user.support.TestSmtpServer;

import jakarta.mail.internet.MimeMessage;

/**
 * Notifications of the messages between members (CHAT-03), from events produced to the real topic as
 * messaging-service does: a push notification right away unless a page is open, an email for every message, none
 * for a message read already, and both switches.
 */
class MessageNotificationTests extends IntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String TITLE = "Peugeot 208 Allure";
    private static final String PREVIEW = "Bonjour, est-elle toujours disponible ?";

    @Autowired
    private KafkaTemplate<String, String> kafka;

    @Autowired
    private MessageEmailJob job;

    private UUID seller;
    private UUID buyer;
    private UUID conversation;

    @BeforeEach
    void members() {
        seller = createAccount("amira@example.tn", "Jasmin-de-Carthage-2026", "ACTIVE");
        buyer = createAccount("karim@example.tn", "Jasmin-de-Carthage-2026", "ACTIVE");
        jdbc.update("UPDATE users SET display_name = 'Karim B.' WHERE id = ?", buyer);
        conversation = UUID.randomUUID();
        device(seller, "phone-token");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            fr | Karim B. vous a écrit         | « Peugeot 208 Allure » : Bonjour, est-elle toujours disponible ?
            ar | راسلك Karim B.               | «Peugeot 208 Allure»: Bonjour, est-elle toujours disponible ?
            en | Karim B. sent you a message   | "Peugeot 208 Allure": Bonjour, est-elle toujours disponible ?""")
    void aNewMessageIsPushedAtOnceAndOpensTheConversation(String lang, String title, String body) throws Exception {
        language(seller, lang);

        UUID eventId = UUID.randomUUID();
        send(sent(eventId, 1, false));

        TestPushSender.Sent notification = push.await(1, TIMEOUT).getFirst();
        assertThat(notification.token()).isEqualTo("phone-token");
        assertThat(notification.message().title()).isEqualTo(title);
        assertThat(notification.message().body()).isEqualTo(body);
        assertThat(notification.message().data()).isEqualTo(Map.of("type", "new-message", "path",
                "/" + lang + "/account/messages/" + conversation));
        awaitProcessed(eventId);
    }

    @Test
    void noPushWhileAPageIsOpenAndNotTwiceForTheSameEvent() throws Exception {
        UUID online = UUID.randomUUID();
        send(sent(online, 1, true));
        UUID again = UUID.randomUUID();
        String event = sent(again, 2, false);
        send(event);
        send(event);

        awaitProcessed(online);
        awaitProcessed(again);
        Thread.sleep(500);
        assertThat(push.sent()).hasSize(1);
    }

    @Test
    void everyNewMessageGetsItsOwnEmailAtOnce() throws Exception {
        language(seller, "fr");
        UUID first = UUID.randomUUID();
        send(sent(first, 1, false));
        awaitProcessed(first);

        job.runOnce();
        MimeMessage email = SMTP.awaitEmails(1, TIMEOUT.toMillis()).getFirst();
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo("amira@example.tn");
        assertThat(email.getSubject()).isEqualTo("Karim B. vous a écrit sur Soukly");
        String link = FRONT_ORIGIN + "/fr/account/messages/" + conversation;
        assertThat(TestSmtpServer.part(email, "text/plain")).contains("Amira Ben Salah",
                "Karim B. vous a écrit au sujet de « Peugeot 208 Allure » :", PREVIEW, "Répondre: " + link,
                FRONT_ORIGIN + "/fr/account/notifications");
        assertThat(TestSmtpServer.part(email, "text/html")).contains("href=\"" + link + "\"",
                "dir=\"auto\">" + PREVIEW + "</p>").doesNotContain("karim@example.tn", "+216");

        // Two more messages a few seconds later, the second while a page is open: one email each, in order
        UUID second = UUID.randomUUID();
        send(sent(second, 2, false, "Je peux passer demain ?"));
        UUID third = UUID.randomUUID();
        send(sent(third, 3, true, "Vers 10 h ?"));
        awaitProcessed(second);
        awaitProcessed(third);
        job.runOnce();
        List<MimeMessage> emails = SMTP.awaitEmails(3, TIMEOUT.toMillis());
        assertThat(emails).hasSize(3);
        assertThat(TestSmtpServer.part(emails.get(1), "text/plain")).contains("Je peux passer demain ?");
        assertThat(TestSmtpServer.part(emails.get(2), "text/plain")).contains("Vers 10 h ?");

        // Nothing left to send, and the same event delivered again sends no second email
        send(sent(third, 3, true, "Vers 10 h ?"));
        Thread.sleep(300);
        job.runOnce();
        assertThat(SMTP.received()).hasSize(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM message_email_queue", Integer.class)).isZero();
    }

    @Test
    void aMessageReadAlreadyGetsNoEmail() throws Exception {
        UUID read = UUID.randomUUID();
        send(read(read, seller, 3));
        awaitProcessed(read);

        // The message delivered late, after the conversation was read: no email, no push
        UUID late = UUID.randomUUID();
        send(sent(late, 3, false));
        awaitProcessed(late);
        job.runOnce();
        Thread.sleep(300);
        assertThat(SMTP.received()).isEmpty();
        assertThat(push.sent()).isEmpty();
    }

    @Test
    void bothSwitchesAreHonoured() throws Exception {
        jdbc.update("INSERT INTO push_preferences (user_id, listing_expiring, post_published, post_failed, new_message,"
                + " new_message_email, updated_at) VALUES (?, true, true, true, false, false, ?)", seller,
                Timestamp.from(clock.instant()));
        UUID eventId = UUID.randomUUID();
        send(sent(eventId, 1, false));
        awaitProcessed(eventId);

        job.runOnce();
        Thread.sleep(300);
        assertThat(push.sent()).isEmpty();
        assertThat(SMTP.received()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM message_email_queue", Integer.class)).isZero();
    }

    @Test
    void theSenderOfAClosedAccountIsAMember() throws Exception {
        jdbc.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ?", buyer);
        language(seller, "en");

        send(sent(UUID.randomUUID(), 1, false));

        assertThat(push.await(1, TIMEOUT).getFirst().message().title()).isEqualTo("A member sent you a message");
    }

    @Test
    void anEventWithoutItsConversationGoesToTheDeadLetterTopic() throws Exception {
        UUID eventId = UUID.randomUUID();
        send(envelope(eventId, MessageEvents.MESSAGE_SENT, seller, "{ \"sequence\": 1 }"));

        assertThat(com.soukly.user.support.TestRedpanda.read(MessageEvents.DLQ_TOPIC,
                record -> record.value() != null && record.value().contains(eventId.toString()),
                records -> !records.isEmpty(), Duration.ofSeconds(40))).hasSize(1);
    }

    private void send(String value) throws Exception {
        kafka.send(MessageEvents.TOPIC, seller.toString(), value).get();
    }

    private String sent(UUID eventId, long sequence, boolean online) {
        return sent(eventId, sequence, online, PREVIEW);
    }

    private String sent(UUID eventId, long sequence, boolean online, String preview) {
        return envelope(eventId, MessageEvents.MESSAGE_SENT, seller, """
                { "conversationId": "%s", "sequence": %d, "listingId": "%s", "listingTitle": "%s",
                  "senderId": "%s", "preview": "%s", "recipientOnline": %s }"""
                .formatted(conversation, sequence, UUID.randomUUID(), TITLE, buyer, preview, online));
    }

    private String read(UUID eventId, UUID reader, long upTo) {
        return envelope(eventId, MessageEvents.CONVERSATION_READ, reader,
                "{ \"conversationId\": \"" + conversation + "\", \"readUpTo\": " + upTo + " }");
    }

    private static String envelope(UUID eventId, String type, UUID userId, String data) {
        return """
                { "eventId": "%s", "type": "%s", "schemaVersion": 1, "occurredAt": "%s", "userId": "%s",
                  "data": %s }""".formatted(eventId, type, Instant.now(), userId, data);
    }

    private void language(UUID userId, String lang) {
        jdbc.update("UPDATE users SET preferred_language = ? WHERE id = ?", lang, userId);
    }

    private void device(UUID owner, String token) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("INSERT INTO push_devices (id, user_id, token, platform, created_at, last_seen_at) "
                + "VALUES (?, ?, ?, 'ANDROID', ?, ?)", UUID.randomUUID(), owner, token, now, now);
    }

    private void awaitProcessed(UUID eventId) throws InterruptedException {
        Instant deadline = Instant.now().plus(TIMEOUT);
        while (processed(eventId) == 0 && Instant.now().isBefore(deadline)) {
            Thread.sleep(100);
        }
        assertThat(processed(eventId)).isEqualTo(1);
    }

    private int processed(UUID eventId) {
        return jdbc.queryForObject("SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class,
                eventId);
    }
}
