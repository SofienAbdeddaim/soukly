package com.soukly.user.message;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.event.MessageSentData;
import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.event.ProcessedEvents;
import com.soukly.user.push.PushNotifications;

/**
 * What a new message does for its recipient (CHAT-03): a push notification right away, unless a page of Soukly is
 * open (the message shows there live), and an email if it is still unread after a delay, at most once per
 * conversation within {@code minGap}. Reading the conversation cancels the email. Deduplicated by {@code eventId}.
 */
@Service
class MessageNotifications {

    private static final Logger log = LoggerFactory.getLogger(MessageNotifications.class);

    private final ProcessedEvents processed;
    private final UserAccountRepository accounts;
    private final PushNotifications push;
    private final MessageEmails emails;
    private final MessageNotificationProperties properties;
    private final Clock clock;

    MessageNotifications(ProcessedEvents processed, UserAccountRepository accounts, PushNotifications push,
            MessageEmails emails, MessageNotificationProperties properties, Clock clock) {
        this.processed = processed;
        this.accounts = accounts;
        this.push = push;
        this.emails = emails;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public void sent(UUID eventId, UUID recipientId, MessageSentData data) {
        Instant now = clock.instant();
        if (!processed.markProcessed(eventId, now)) {
            log.info("Message event {} was processed already: no second notification", eventId);
            return;
        }
        UserAccount recipient = accounts.findById(recipientId).orElse(null);
        if (recipient == null || recipient.status() != AccountStatus.ACTIVE) {
            log.info("No notification for event {}: account {} is not active", eventId, recipientId);
            return;
        }
        boolean unread = emails.pending(recipientId, data.conversationId(), data.sequence(), data.senderId(),
                data.listingTitle(), data.preview(), now.plus(properties.delay()), properties.minGap().toSeconds());
        if (unread && !data.recipientOnline()) {
            push.newMessage(recipient, data.conversationId(), senderName(data.senderId()), data.listingTitle(),
                    data.preview());
        }
    }

    @Transactional
    public void read(UUID eventId, UUID readerId, UUID conversationId, long readUpTo) {
        if (!processed.markProcessed(eventId, clock.instant())) {
            return;
        }
        emails.read(readerId, conversationId, readUpTo);
    }

    /** Display name of an active member, {@code null} otherwise (the texts then say "a member"). */
    String senderName(UUID senderId) {
        return accounts.findById(senderId).filter(account -> account.status() == AccountStatus.ACTIVE)
                .map(UserAccount::displayName).orElse(null);
    }
}
