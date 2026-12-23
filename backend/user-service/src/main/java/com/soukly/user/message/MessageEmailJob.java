package com.soukly.user.message;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.mail.NewMessageMailer;
import com.soukly.user.mail.NewMessageMailer.MessageMailNotSentException;
import com.soukly.user.push.PushPreferences;

/**
 * Sends the emails of the messages still unread after the delay (CHAT-03), every {@code check-interval}. The due rows
 * are locked ({@code FOR UPDATE SKIP LOCKED}), so two instances never send the same email. An email the member turned
 * off, or for a closed account, is dropped; one the SMTP server refused is tried again after {@code retry-after}.
 */
@Component
class MessageEmailJob {

    private static final Logger log = LoggerFactory.getLogger(MessageEmailJob.class);

    private final MessageEmails emails;
    private final UserAccountRepository accounts;
    private final PushPreferences preferences;
    private final NewMessageMailer mailer;
    private final MessageNotifications notifications;
    private final MessageNotificationProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    MessageEmailJob(MessageEmails emails, UserAccountRepository accounts, PushPreferences preferences,
            NewMessageMailer mailer, MessageNotifications notifications, MessageNotificationProperties properties,
            PlatformTransactionManager transactions, Clock clock) {
        this.emails = emails;
        this.accounts = accounts;
        this.preferences = preferences;
        this.mailer = mailer;
        this.notifications = notifications;
        this.properties = properties;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${soukly.user.message-emails.check-interval:PT1M}",
            initialDelayString = "${soukly.user.message-emails.check-interval:PT1M}")
    void run() {
        try {
            while (runOnce() >= properties.batchSize()) {
                // a full batch: there may be more
            }
        } catch (RuntimeException e) {
            log.warn("Message email job failed: {}", e.getClass().getName());
        }
    }

    /** @return the due emails handled */
    int runOnce() {
        Integer handled = transaction.execute(status -> {
            Instant now = clock.instant();
            List<MessageEmails.Due> due = emails.lockDue(now, properties.batchSize());
            for (MessageEmails.Due email : due) {
                handle(email, now);
            }
            return due.size();
        });
        return handled == null ? 0 : handled;
    }

    private void handle(MessageEmails.Due email, Instant now) {
        UserAccount recipient = accounts.findById(email.recipientId()).orElse(null);
        if (recipient == null || recipient.status() != AccountStatus.ACTIVE
                || !preferences.of(recipient.id()).newMessageEmail()) {
            emails.dropped(email);
            return;
        }
        try {
            mailer.send(recipient, email.conversationId(), notifications.senderName(email.senderId()),
                    email.listingTitle(), email.preview());
            emails.sent(email, now);
        } catch (MessageMailNotSentException e) {
            log.warn("{}; tried again in {}", e.getMessage(), properties.retryAfter());
            emails.retryAt(email, now.plus(properties.retryAfter()));
        }
    }
}
