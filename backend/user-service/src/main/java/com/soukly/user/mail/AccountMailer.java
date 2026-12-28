package com.soukly.user.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriComponentsBuilder;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import com.soukly.user.account.Language;
import com.soukly.user.config.UserProperties;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

/**
 * Sends the account emails after the transaction commits (nothing is sent when it rolls back), on a separate
 * thread. A failure is logged and never fails the request: the user can ask for another email.
 */
@Component
class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JavaMailSender sender;
    private final SpringTemplateEngine templates;
    private final ResourceBundleMessageSource messages;
    private final UserProperties properties;

    AccountMailer(JavaMailSender sender, SpringTemplateEngine mailTemplateEngine,
            ResourceBundleMessageSource mailMessages, UserProperties properties) {
        this.sender = sender;
        this.templates = mailTemplateEngine;
        this.messages = mailMessages;
        this.properties = properties;
    }

    @Async
    @TransactionalEventListener
    void send(AccountMail mail) {
        String template = switch (mail) {
            case AccountMail.Verification v -> "verification";
            case AccountMail.AccountExists e -> "account-exists";
            case AccountMail.PasswordReset r -> "password-reset";
            case AccountMail.PasswordChanged c -> "password-changed";
            case AccountMail.EmailChangeConfirmation c -> "email-change";
            case AccountMail.EmailChangeRequested r -> "email-change-requested";
            case AccountMail.AccountDeleted d -> "account-deleted";
            case AccountMail.ProBadgeApproved a -> "pro-badge-approved";
            case AccountMail.ProBadgeRefused r -> "pro-badge-refused";
            case AccountMail.ProBadgeWithdrawn w -> "pro-badge-withdrawn";
            case AccountMail.ProProfileApproved a -> "pro-profile-approved";
            case AccountMail.ProProfileDeclined d -> "pro-profile-declined";
            case AccountMail.ProRequestReceived r -> "pro-request";
            case AccountMail.AccountSuspended a -> "account-suspended";
            case AccountMail.MessagesReported r -> "messages-reported";
            case AccountMail.ContactMessage c -> "contact-message";
        };
        try {
            Context context = context(mail);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mailFrom());
            helper.setTo(mail.to());
            if (mail instanceof AccountMail.ContactMessage contact) {
                helper.setReplyTo(contact.senderEmail());
            }
            helper.setSubject(messages.getMessage(template + ".subject", null, mail.language().locale()));
            helper.setText(templates.process(template + ".txt", context),
                    templates.process(template + ".html", context));
            sender.send(message);
            log.info("Sent {} email to user {}", template, mail.userId());
        } catch (MessagingException | RuntimeException e) {
            // The exception message may contain the address: log its type and root cause type only.
            log.error("Could not send {} email to user {}: {} (root cause: {})", template, mail.userId(),
                    e.getClass().getName(), rootCause(e).getClass().getName());
        }
    }

    private Context context(AccountMail mail) {
        String lang = mail.language().code();
        Context context = new Context(mail.language().locale());
        context.setVariable("lang", lang);
        context.setVariable("dir", mail.language().isRightToLeft() ? "rtl" : "ltr");
        context.setVariable("displayName", mail.displayName());
        switch (mail) {
            case AccountMail.Verification v -> {
                context.setVariable("verifyUrl", UriComponentsBuilder
                        .fromUriString(properties.frontUrl("/" + lang + "/account/verify-email"))
                        .queryParam("token", v.token()).build().toUriString());
                // A string, so that MessageFormat keeps Western digits in Arabic (as written in Tunisia)
                context.setVariable("validityHours", String.valueOf(properties.verificationTokenTtl().toHours()));
            }
            case AccountMail.AccountExists e -> {
                context.setVariable("loginUrl", properties.frontUrl("/" + lang + "/account/login"));
                context.setVariable("forgotPasswordUrl", properties.frontUrl("/" + lang + "/account/forgot-password"));
            }
            case AccountMail.PasswordReset r -> {
                context.setVariable("resetUrl", UriComponentsBuilder
                        .fromUriString(properties.frontUrl("/" + lang + "/account/reset-password"))
                        .queryParam("token", r.token()).build().toUriString());
                context.setVariable("validityMinutes",
                        String.valueOf(properties.passwordResetTokenTtl().toMinutes()));
            }
            case AccountMail.PasswordChanged c -> {
                context.setVariable("changedAt", dateTime(c.changedAt(), mail.language()));
                context.setVariable("forgotPasswordUrl", properties.frontUrl("/" + lang + "/account/forgot-password"));
            }
            case AccountMail.EmailChangeConfirmation c -> {
                context.setVariable("confirmUrl", UriComponentsBuilder
                        .fromUriString(properties.frontUrl("/" + lang + "/account/confirm-email"))
                        .queryParam("token", c.token()).build().toUriString());
                context.setVariable("validityHours", String.valueOf(properties.emailChangeTokenTtl().toHours()));
            }
            case AccountMail.EmailChangeRequested r -> {
                context.setVariable("newEmail", r.newEmail());
                context.setVariable("forgotPasswordUrl", properties.frontUrl("/" + lang + "/account/forgot-password"));
            }
            case AccountMail.AccountDeleted d ->
                context.setVariable("purgeDays", String.valueOf(properties.accountPurgeAfter().toDays()));
            case AccountMail.ProBadgeApproved a -> {
                context.setVariable("businessName", a.businessName());
                context.setVariable("shopUrl", properties.frontUrl("/" + lang + "/pro/" + a.slug()));
            }
            case AccountMail.ProBadgeRefused r -> {
                context.setVariable("businessName", r.businessName());
                context.setVariable("reason", r.reason());
                context.setVariable("proUrl", properties.frontUrl("/" + lang + "/account/pro"));
            }
            case AccountMail.ProBadgeWithdrawn w -> {
                context.setVariable("businessName", w.businessName());
                context.setVariable("reason", w.reason());
                context.setVariable("proUrl", properties.frontUrl("/" + lang + "/account/pro"));
            }
            case AccountMail.ProProfileApproved a -> {
                context.setVariable("businessName", a.businessName());
                context.setVariable("shopUrl", properties.frontUrl("/" + lang + "/pro/" + a.slug()));
            }
            case AccountMail.ProProfileDeclined d -> {
                context.setVariable("businessName", d.businessName());
                context.setVariable("reason", d.reason());
                context.setVariable("proUrl", properties.frontUrl("/" + lang + "/account/pro"));
            }
            case AccountMail.ProRequestReceived r -> {
                context.setVariable("kind", r.kind());
                context.setVariable("businessName", r.businessName());
                context.setVariable("prosUrl", properties.frontUrl("/" + lang + "/account/pros"));
            }
            case AccountMail.AccountSuspended a ->
                context.setVariable("until", a.until() == null ? null : date(a.until(), mail.language()));
            case AccountMail.MessagesReported r ->
                context.setVariable("rulesUrl", properties.frontUrl("/" + lang + "/legal/posting-rules"));
            case AccountMail.ContactMessage c -> {
                context.setVariable("senderName", c.senderName());
                context.setVariable("senderEmail", c.senderEmail());
                context.setVariable("topic", c.topic().name().toLowerCase(java.util.Locale.ROOT));
                context.setVariable("pageLanguage", c.pageLanguage().code());
                context.setVariable("message", c.message());
                context.setVariable("sentAt", dateTime(c.sentAt(), mail.language()));
            }
        }
        return context;
    }

    /** Date and time in Tunis, with Western digits in Arabic as written in Tunisia (locale {@code ar-TN}). */
    static String dateTime(Instant instant, Language language) {
        Locale locale = Locale.forLanguageTag(language.code() + "-TN");
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT).withLocale(locale)
                .format(instant.atZone(TUNIS));
    }

    /** Date in Tunis, with Western digits in Arabic as written in Tunisia (locale {@code ar-TN}). */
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
}
