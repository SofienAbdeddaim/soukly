package com.soukly.user.social;

import java.time.Clock;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.event.SocialEvents;
import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.event.ProcessedEvents;
import com.soukly.user.push.PushNotifications;

/**
 * Push notifications of the posts of a listing on the seller's Facebook Page or Instagram account (MOB-06): published,
 * or failed for good. No email for these. A failure because the network refused the connection
 * ({@code needs-reconnect}) gets no notification of its own: {@code social.connection.needs-reconnect} tells the
 * member, at most once a day. Deduplicated by {@code eventId} like the emails.
 */
@Service
class PostNotifications {

    private static final Logger log = LoggerFactory.getLogger(PostNotifications.class);

    private final ProcessedEvents processed;
    private final UserAccountRepository accounts;
    private final PushNotifications push;
    private final Clock clock;

    PostNotifications(ProcessedEvents processed, UserAccountRepository accounts, PushNotifications push, Clock clock) {
        this.processed = processed;
        this.accounts = accounts;
        this.push = push;
        this.clock = clock;
    }

    @Transactional
    public void published(UUID eventId, UUID userId, UUID listingId, String network, String title) {
        UserAccount account = account(eventId, userId);
        if (account != null) {
            push.postPublished(account, listingId, network, title);
        }
    }

    @Transactional
    public void failed(UUID eventId, UUID userId, String network, String title, String reason) {
        UserAccount account = account(eventId, userId);
        if (account != null && !SocialEvents.REASON_NEEDS_RECONNECT.equals(reason)) {
            push.postFailed(account, network, title);
        }
    }

    /** The active account of a first delivery, or {@code null}. */
    private UserAccount account(UUID eventId, UUID userId) {
        if (!processed.markProcessed(eventId, clock.instant())) {
            log.info("Social event {} was processed already: no second notification", eventId);
            return null;
        }
        UserAccount account = accounts.findById(userId).orElse(null);
        if (account == null || account.status() != AccountStatus.ACTIVE) {
            log.info("No notification for event {}: account {} is not active", eventId, userId);
            return null;
        }
        return account;
    }
}
