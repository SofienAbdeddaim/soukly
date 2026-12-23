package com.soukly.user.push;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.soukly.user.account.Language;
import com.soukly.user.account.UserAccount;

/**
 * The push notifications of an account (MOB-06), in its language, to every device it signed in on with the app, if
 * the member left that type on. Called by the consumers of the listing and social events in the transaction that
 * records the event (and sends the email): the notification leaves after the commit, so a notification that cannot
 * be sent never sends the email a second time, and is not tried again. A token that Firebase no longer knows is
 * forgotten.
 */
@Service
public class PushNotifications {

    private static final Logger log = LoggerFactory.getLogger(PushNotifications.class);

    /** Dates are shown in the time zone of Tunisia, like in the emails. */
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** Longer titles of listings are cut, so that the text of the notification stays readable. */
    static final int MAX_TITLE = 80;

    private final PushDevices devices;
    private final PushPreferences preferences;
    private final PushSender sender;
    private final ResourceBundleMessageSource messages;

    PushNotifications(PushDevices devices, PushPreferences preferences, PushSender sender,
            @Qualifier("pushMessages") ResourceBundleMessageSource messages) {
        this.devices = devices;
        this.preferences = preferences;
        this.sender = sender;
        this.messages = messages;
    }

    /** A listing expires soon (ANN-03): opens "My listings". */
    public void listingExpiring(UserAccount account, String title, Instant expiresAt) {
        Language language = account.preferredLanguage();
        notifyAfterCommit(account.id(), PushKind.LISTING_EXPIRING, language, null,
                new Object[] { cut(title), date(expiresAt, language) }, "/account/listings");
    }

    /** A listing was posted on the seller's Page or Instagram account: opens the listing. */
    public void postPublished(UserAccount account, UUID listingId, String network, String title) {
        notifyAfterCommit(account.id(), PushKind.POST_PUBLISHED, account.preferredLanguage(), network,
                new Object[] { cut(title) }, "/listings/" + listingId);
    }

    /** A post failed for good: opens "My networks". */
    public void postFailed(UserAccount account, String network, String title) {
        notifyAfterCommit(account.id(), PushKind.POST_FAILED, account.preferredLanguage(), network,
                new Object[] { cut(title) }, "/account/social");
    }

    /** A network must be connected again: opens "My networks". */
    public void needsReconnect(UserAccount account, String network) {
        notifyAfterCommit(account.id(), PushKind.CONNECTION_NEEDS_RECONNECT, account.preferredLanguage(), network,
                new Object[0], "/account/social");
    }

    /**
     * A member wrote about a listing (CHAT-03): opens the conversation. The start of the message is shown, like in the
     * notifications of other messaging apps; only the recipient gets it. {@code senderName} is {@code null} for a
     * closed account.
     */
    public void newMessage(UserAccount account, UUID conversationId, String senderName, String listingTitle,
            String preview) {
        Language language = account.preferredLanguage();
        String sender = senderName != null ? senderName
                : messages.getMessage("push.new-message.someone", null, language.locale());
        notifyAfterCommit(account.id(), PushKind.NEW_MESSAGE, language, null,
                new Object[] { sender, cut(listingTitle), preview }, "/account/messages/" + conversationId);
    }

    private void notifyAfterCommit(UUID userId, PushKind kind, Language language, String network, Object[] args,
            String path) {
        if (!sender.enabled()) {
            return;
        }
        PushMessage message = message(kind, language, network, args, path);
        Runnable send = () -> send(userId, kind, message);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    PushMessage message(PushKind kind, Language language, String network, Object[] args, String path) {
        String suffix = network == null ? "" : "." + network.toLowerCase(Locale.ROOT);
        Locale locale = language.locale();
        String title = messages.getMessage("push." + kind.code() + ".title" + suffix, args, locale);
        String body = messages.getMessage("push." + kind.code() + ".body" + suffix, args, locale);
        return new PushMessage(title, body, Map.of("type", kind.code(), "path", "/" + language.code() + path));
    }

    private void send(UUID userId, PushKind kind, PushMessage message) {
        try {
            if (!preferences.of(userId).allows(kind)) {
                log.info("No {} notification for user {}: turned off in the settings", kind.code(), userId);
                return;
            }
            List<PushDevice> targets = devices.of(userId);
            int sent = 0;
            for (PushDevice device : targets) {
                PushSender.Result result = sender.send(device.token(), message);
                if (result == PushSender.Result.SENT) {
                    sent++;
                } else if (result == PushSender.Result.TOKEN_INVALID) {
                    devices.deleteToken(device.token());
                }
            }
            if (!targets.isEmpty()) {
                log.info("Sent {} notification to {} of {} device(s) of user {}", kind.code(), sent, targets.size(),
                        userId);
            }
        } catch (RuntimeException e) {
            // The event is recorded already: a notification is never worth a second email
            log.warn("Could not send the {} notification to user {}: {}", kind.code(), userId,
                    e.getClass().getSimpleName());
        }
    }

    private static String cut(String title) {
        String trimmed = title == null ? "" : title.strip();
        return trimmed.length() <= MAX_TITLE ? trimmed : trimmed.substring(0, MAX_TITLE - 1).strip() + "…";
    }

    /** Long date of the language, with Western digits in Arabic as written in Tunisia (locale {@code ar-TN}). */
    private static String date(Instant instant, Language language) {
        Locale locale = Locale.forLanguageTag(language.code() + "-TN");
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(instant.atZone(TUNIS));
    }
}
