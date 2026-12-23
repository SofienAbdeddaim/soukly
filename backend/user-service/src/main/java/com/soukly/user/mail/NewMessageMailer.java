package com.soukly.user.mail;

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
 * Email "you have a new message" (CHAT-03), sent by the job of the unread messages when a message is still unread
 * after a delay. It shows the start of the last message, never the address or phone of the sender.
 */
@Component
public class NewMessageMailer {

    private static final Logger log = LoggerFactory.getLogger(NewMessageMailer.class);

    static final String TEMPLATE = "new-message";

    private final JavaMailSender sender;
    private final SpringTemplateEngine templates;
    private final ResourceBundleMessageSource messages;
    private final UserProperties properties;

    NewMessageMailer(JavaMailSender sender, SpringTemplateEngine mailTemplateEngine,
            ResourceBundleMessageSource mailMessages, UserProperties properties) {
        this.sender = sender;
        this.templates = mailTemplateEngine;
        this.messages = mailMessages;
        this.properties = properties;
    }

    /**
     * @param senderName   display name of the member who wrote; {@code null} for a closed account
     * @param listingTitle the listing the conversation is about
     * @param preview      start of the last unread message
     * @throws MessageMailNotSentException the SMTP server refused or could not be reached; its message never contains
     *                                     the address
     */
    public void send(UserAccount account, UUID conversationId, String senderName, String listingTitle,
            String preview) {
        Language language = account.preferredLanguage();
        String lang = language.code();
        Context context = new Context(language.locale());
        context.setVariable("lang", lang);
        context.setVariable("dir", language.isRightToLeft() ? "rtl" : "ltr");
        context.setVariable("displayName", account.displayName());
        String writer = senderName != null ? senderName
                : messages.getMessage(TEMPLATE + ".someone", null, language.locale());
        context.setVariable("senderName", writer);
        context.setVariable("listingTitle", listingTitle);
        context.setVariable("preview", preview);
        String subject = messages.getMessage(TEMPLATE + ".subject", new Object[] { writer }, language.locale());
        context.setVariable("subject", subject);
        context.setVariable("conversationUrl", properties.frontUrl("/" + lang + "/account/messages/" + conversationId));
        context.setVariable("settingsUrl", properties.frontUrl("/" + lang + "/account/notifications"));
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(properties.mailFrom());
            helper.setTo(account.email());
            helper.setSubject(subject);
            helper.setText(templates.process(TEMPLATE + ".txt", context), templates.process(TEMPLATE + ".html",
                    context));
            sender.send(message);
            log.info("Sent {} email to user {}", TEMPLATE, account.id());
        } catch (MessagingException | MailException e) {
            // The exception message may contain the address: only types are kept, and the cause is not attached.
            throw new MessageMailNotSentException("Could not send the " + TEMPLATE + " email to user " + account.id()
                    + ": " + e.getClass().getName());
        }
    }

    /** The email was not sent; tried again by the next run of the job. */
    public static class MessageMailNotSentException extends RuntimeException {

        MessageMailNotSentException(String message) {
            super(message);
        }
    }
}
