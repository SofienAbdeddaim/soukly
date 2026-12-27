package com.soukly.user.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import com.soukly.user.account.Language;
import com.soukly.user.account.UserAccount;
import com.soukly.user.config.UserProperties;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Emails about listings: the reminder of a listing that expires soon (ANN-03), the notice of a listing removed by
 * Soukly, and the daily count of reported listings for the owners (ADM-01). Sent synchronously: a failure is thrown,
 * so that the event is retried and finally sent to the DLQ.
 */
@Component
public class ListingReminderMailer {

    private static final Logger log = LoggerFactory.getLogger(ListingReminderMailer.class);

    static final String TEMPLATE = "listing-expiring";
    static final String REMOVED_TEMPLATE = "listing-removed";
    static final String DIGEST_TEMPLATE = "moderation-digest";

    /** Reasons of a removal that have a text (ADM-01). */
    private static final Set<String> REMOVAL_REASONS = Set.of("SCAM", "FORBIDDEN", "WRONG_CATEGORY", "DUPLICATE",
            "SOLD", "OTHER");

    /** Dates are shown in the time zone of Tunisia. */
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JavaMailSender sender;
    private final SpringTemplateEngine templates;
    private final ResourceBundleMessageSource messages;
    private final UserProperties properties;

    ListingReminderMailer(JavaMailSender sender, SpringTemplateEngine mailTemplateEngine,
            ResourceBundleMessageSource mailMessages, UserProperties properties) {
        this.sender = sender;
        this.templates = mailTemplateEngine;
        this.messages = mailMessages;
        this.properties = properties;
    }

    /**
     * @throws ReminderNotSentException the SMTP server refused or could not be reached; its message never contains
     *                                  the address
     */
    public void sendExpiryReminder(UserAccount account, UUID listingId, String title, Instant expiresAt) {
        Language language = account.preferredLanguage();
        Context context = context(account);
        // Not "title": the layout fragment has a parameter of that name (the subject)
        context.setVariable("listingTitle", title);
        context.setVariable("expiryDate", date(expiresAt, language));
        // Page "My listings" of ANN-05, tab of the published listings
        context.setVariable("listingsUrl", properties.frontUrl("/" + language.code() + "/account/listings"));
        send(account, TEMPLATE, new Object[] { title }, context, "listing " + listingId);
    }

    /**
     * Email of a listing removed by an owner of Soukly (ADM-01): the reason, the note of the owner, and a link to the
     * posting rules. Never says who reported the listing.
     *
     * @param reason a reason of listing-service ({@code SCAM}...); an unknown one is shown as {@code OTHER}
     * @param note   null when the owner wrote nothing
     * @throws ReminderNotSentException the SMTP server refused or could not be reached
     */
    public void sendRemovalNotice(UserAccount account, UUID listingId, String title, String reason, String note) {
        Language language = account.preferredLanguage();
        Context context = context(account);
        context.setVariable("listingTitle", title);
        context.setVariable("reason", REMOVAL_REASONS.contains(reason) ? reason : "OTHER");
        context.setVariable("note", note == null || note.isBlank() ? null : note);
        context.setVariable("rulesUrl", properties.frontUrl("/" + language.code() + "/legal/posting-rules"));
        send(account, REMOVED_TEMPLATE, new Object[] { title }, context, "listing " + listingId);
    }

    /**
     * Daily email of an owner of Soukly when reported listings wait for a decision (ADM-01): their count only.
     *
     * @throws ReminderNotSentException the SMTP server refused or could not be reached
     */
    public void sendModerationDigest(UserAccount owner, long count) {
        Language language = owner.preferredLanguage();
        Context context = context(owner);
        context.setVariable("count", count);
        context.setVariable("queueUrl", properties.frontUrl("/" + language.code() + "/account/admin"));
        send(owner, DIGEST_TEMPLATE, new Object[] { count }, context, count + " open report(s)");
    }

    private static Context context(UserAccount account) {
        Language language = account.preferredLanguage();
        Context context = new Context(language.locale());
        context.setVariable("lang", language.code());
        context.setVariable("dir", language.isRightToLeft() ? "rtl" : "ltr");
        context.setVariable("displayName", account.displayName());
        return context;
    }

    /** @param about what the email is about in the log, never personal data */
    private void send(UserAccount account, String template, Object[] subjectArgs, Context context, String about) {
        Language language = account.preferredLanguage();
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mailFrom());
            helper.setTo(account.email());
            helper.setSubject(messages.getMessage(template + ".subject", subjectArgs, language.locale()));
            helper.setText(templates.process(template + ".txt", context), templates.process(template + ".html",
                    context));
            sender.send(message);
            log.info("Sent {} email to user {} for {}", template, account.id(), about);
        } catch (MessagingException | MailException e) {
            // The exception message may contain the address: only types are kept, and the cause is not attached.
            throw new ReminderNotSentException("Could not send the " + template + " email to user " + account.id()
                    + ": " + e.getClass().getName() + " (root cause: " + rootCause(e).getClass().getName() + ")");
        }
    }

    /** Long date of the language, with Western digits in Arabic as written in Tunisia (locale {@code ar-TN}). */
    static String date(Instant instant, Language language) {
        Locale locale = Locale.forLanguageTag(language.code() + "-TN");
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(instant.atZone(TUNIS));
    }

    private static Throwable rootCause(Throwable e) {
        Throwable cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** The reminder was not sent; retried by the consumer. */
    public static class ReminderNotSentException extends RuntimeException {

        ReminderNotSentException(String message) {
            super(message);
        }
    }
}
