package com.soukly.user.contact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.TestSmtpServer;

import jakarta.mail.Address;
import jakarta.mail.internet.MimeMessage;

/** Contact form: the message goes to every owner, answerable from their mailbox, and is never stored. */
class ContactTests extends IntegrationTest {

    private static final String MESSAGE = "Bonjour, comment devenir vendeur pro sur Soukly ?\nMerci";

    @Test
    void theMessageGoesToEveryOwnerWithTheVisitorAsReplyTo() throws Exception {
        contact("Sami Ben Ali", "Sami@Example.tn", "PRO", MESSAGE, "").andExpect(status().isNoContent());

        // Emails of other tests may still arrive: this test looks for its own
        MimeMessage email = SMTP.awaitEmail(found -> recipient(found).equals("owner@soukly.test")
                && TestSmtpServer.part(found, "text/plain").contains("Sami Ben Ali"));
        SMTP.awaitEmail(found -> recipient(found).equals("other-owner@soukly.test")
                && TestSmtpServer.part(found, "text/plain").contains("Sami Ben Ali"));
        assertThat(email.getSubject()).isEqualTo("Nouveau message du formulaire de contact Soukly");
        Address[] replyTo = email.getReplyTo();
        assertThat(replyTo).hasSize(1);
        assertThat(replyTo[0].toString()).isEqualTo("sami@example.tn");
        String text = TestSmtpServer.part(email, "text/plain");
        assertThat(text).contains("Sami Ben Ali", "sami@example.tn", "Compte pro", "comment devenir vendeur pro");
        // Only the hash of the address is kept, never the message
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contact_requests", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT sender_hash FROM contact_requests", String.class))
                .hasSize(64).doesNotContain("sami");
    }

    @Test
    void eachFieldIsChecked() throws Exception {
        contact("", "not-an-email", "NOPE", "short", "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].code").value("name.required"))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].code").value("email.format"))
                .andExpect(jsonPath("$.errors[?(@.field == 'topic')].code").value("topic.required"))
                .andExpect(jsonPath("$.errors[?(@.field == 'message')].code").value("message.length"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contact_requests", Long.class)).isZero();
    }

    @Test
    void aRobotFillingTheHiddenFieldGetsASuccessButNothingIsSent() throws Exception {
        contact("Bot", "bot@example.tn", "OTHER", MESSAGE, "https://spam.example").andExpect(status().isNoContent());

        Thread.sleep(500);
        // Emails of other tests may still arrive (sent after their transaction): none comes from this robot
        assertThat(SMTP.received()).noneMatch(email -> TestSmtpServer.part(email, "text/plain").contains("bot@"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contact_requests", Long.class)).isZero();
    }

    @Test
    void threeMessagesAnHourFromOneAddress() throws Exception {
        for (int i = 0; i < 3; i++) {
            contact("Sami", "sami@example.tn", "QUESTION", MESSAGE, null).andExpect(status().isNoContent());
        }
        contact("Sami", "SAMI@example.tn", "QUESTION", MESSAGE, null)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("contact-throttled"));
        // Another address still can
        contact("Leila", "leila@example.tn", "QUESTION", MESSAGE, null).andExpect(status().isNoContent());

        clock.advance(java.time.Duration.ofMinutes(61));
        contact("Sami", "sami@example.tn", "QUESTION", MESSAGE, null).andExpect(status().isNoContent());
    }

    private static String recipient(MimeMessage email) {
        try {
            return email.getAllRecipients()[0].toString();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }

    private ResultActions contact(String name, String email, String topic, String message, String website)
            throws Exception {
        String body = JSON.writeValueAsString(new java.util.LinkedHashMap<String, Object>() {
            {
                put("name", name);
                put("email", email);
                put("topic", topic);
                put("message", message);
                put("language", "fr");
                put("website", website);
            }
        });
        return mockMvc.perform(post("/users/contact").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static final tools.jackson.databind.json.JsonMapper JSON =
            tools.jackson.databind.json.JsonMapper.builder().build();
}
