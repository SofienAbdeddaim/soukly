package com.soukly.user.owner;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.TestSmtpServer;

import jakarta.mail.internet.MimeMessage;

/** Daily email of the owners when reported listings wait (ADM-01): the count only, to active owner accounts. */
class ModerationDigestTests extends IntegrationTest {

    @Autowired
    private ModerationDigest digest;

    @Test
    void activeOwnersGetTheCountInTheirLanguage() throws Exception {
        createAccount(OWNER_EMAIL, "Jasmin-de-Carthage-2026", "ACTIVE");
        jdbc.update("UPDATE users SET preferred_language = 'fr' WHERE email = ?", OWNER_EMAIL);
        // The other owner address has a pending account: nothing for it
        createAccount("other-owner@soukly.test", "Jasmin-de-Carthage-2026", "PENDING_VERIFICATION");
        createAccount("member@example.tn", "Jasmin-de-Carthage-2026", "ACTIVE");

        digest.send(3);

        MimeMessage email = SMTP.awaitEmails(1, 30_000).getFirst();
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo(OWNER_EMAIL);
        assertThat(email.getSubject()).isEqualTo("Modération : 3 annonce(s) signalée(s) en attente");
        assertThat(TestSmtpServer.part(email, "text/plain"))
                .contains("Ouvrir la file: " + FRONT_ORIGIN + "/fr/account/admin");
        Thread.sleep(500);
        assertThat(SMTP.received()).hasSize(1);
    }

    @Test
    void anEmptyQueueSendsNothing() throws Exception {
        createAccount(OWNER_EMAIL, "Jasmin-de-Carthage-2026", "ACTIVE");

        digest.send(0);

        Thread.sleep(500);
        assertThat(SMTP.received()).isEmpty();
    }
}
