package com.soukly.user.contact;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.Language;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.mail.AccountMail;
import com.soukly.user.owner.OwnerProperties;
import com.soukly.user.registration.EmailAddresses;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;
import com.soukly.user.token.OpaqueTokens;

/**
 * Contact form of the site: the message goes by email to every address of {@code OWNER_EMAILS}, with the visitor's
 * address as Reply-To, so that the owners answer from their mailbox. Nothing of the message is stored: only the hash
 * of the sender address and the time, for the limits. No copy is sent to the visitor, so that the form cannot be used
 * to send emails to someone else's address.
 */
@Service
@EnableConfigurationProperties(ContactProperties.class)
public class ContactService {

    static final int NAME_MAX_LENGTH = 80;
    static final int MESSAGE_MIN_LENGTH = 10;
    static final int MESSAGE_MAX_LENGTH = 3000;

    private static final Logger log = LoggerFactory.getLogger(ContactService.class);

    private final JdbcClient jdbc;
    private final List<String> owners;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher mails;
    private final ContactProperties limits;
    private final Clock clock;

    ContactService(JdbcClient jdbc, OwnerProperties owners, UserAccountRepository users,
            ApplicationEventPublisher mails, ContactProperties limits, Clock clock) {
        this.jdbc = jdbc;
        this.owners = owners.emails();
        this.users = users;
        this.mails = mails;
        this.limits = limits;
        this.clock = clock;
    }

    /**
     * Sends the message to the owners.
     *
     * @throws InvalidRequestException      a field is missing or invalid
     * @throws ContactThrottledException    too many messages from this address or from everybody
     * @throws ContactUnavailableException  {@code OWNER_EMAILS} is empty
     */
    @Transactional
    public void send(ContactRequest request) {
        String name = request.name() == null ? "" : request.name().strip();
        String email = EmailAddresses.normalize(request.email());
        String message = request.message() == null ? "" : request.message().strip();
        ContactTopic topic = topic(request.topic());
        List<FieldError> errors = new ArrayList<>();
        if (name.isEmpty()) {
            errors.add(new FieldError("name", "name.required"));
        } else if (name.length() > NAME_MAX_LENGTH) {
            errors.add(new FieldError("name", "name.length"));
        }
        if (email == null || email.isEmpty()) {
            errors.add(new FieldError("email", "email.required"));
        } else if (!EmailAddresses.isValid(email)) {
            errors.add(new FieldError("email", "email.format"));
        }
        if (topic == null) {
            errors.add(new FieldError("topic", "topic.required"));
        }
        if (message.isEmpty()) {
            errors.add(new FieldError("message", "message.required"));
        } else if (message.length() < MESSAGE_MIN_LENGTH || message.length() > MESSAGE_MAX_LENGTH) {
            errors.add(new FieldError("message", "message.length"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        if (request.website() != null && !request.website().isBlank()) {
            // A robot filled the hidden field: answered like a success, nothing is sent.
            log.info("Contact message dropped: hidden field filled");
            return;
        }
        if (owners.isEmpty()) {
            throw new ContactUnavailableException();
        }
        Instant now = clock.instant();
        String sender = OpaqueTokens.sha256Hex(email);
        // One sender at a time, so that two calls at once cannot both pass the limit.
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtext(:sender))").param("sender", sender).query().singleRow();
        long fromSender = count("sender_hash = :sender AND created_at > :since", sender, now.minus(Duration.ofHours(1)));
        long today = count("created_at > :since", null, now.minus(Duration.ofDays(1)));
        if (fromSender >= limits.perSenderPerHour() || today >= limits.perDay()) {
            throw new ContactThrottledException();
        }
        jdbc.sql("INSERT INTO contact_requests (sender_hash, created_at) VALUES (:sender, :now)")
                .param("sender", sender).param("now", java.sql.Timestamp.from(now)).update();
        Language language = language(request.language());
        for (String owner : owners) {
            var account = users.findByEmail(owner).filter(found -> found.status() == AccountStatus.ACTIVE);
            mails.publishEvent(new AccountMail.ContactMessage(account.map(found -> found.id()).orElse(null), owner,
                    account.map(found -> found.displayName()).orElse(null),
                    account.map(found -> found.preferredLanguage()).orElse(Language.DEFAULT), name, email, topic,
                    language, message, now));
        }
        log.info("Contact message about {} sent to {} owner(s)", topic, owners.size());
    }

    /** The hashes are only needed for the limits: a day is enough. */
    @Scheduled(cron = "${soukly.user.contact.purge-cron:0 40 3 * * *}", zone = "Africa/Tunis")
    @Transactional
    public void purge() {
        int deleted = jdbc.sql("DELETE FROM contact_requests WHERE created_at < :before")
                .param("before", java.sql.Timestamp.from(clock.instant().minus(Duration.ofDays(2)))).update();
        if (deleted > 0) {
            log.info("Purged {} contact request(s)", deleted);
        }
    }

    private long count(String where, String sender, Instant since) {
        var statement = jdbc.sql("SELECT count(*) FROM contact_requests WHERE " + where)
                .param("since", java.sql.Timestamp.from(since));
        if (sender != null) {
            statement = statement.param("sender", sender);
        }
        return statement.query(Long.class).single();
    }

    private static Language language(String code) {
        try {
            return code == null ? Language.DEFAULT : Language.fromCode(code);
        } catch (IllegalArgumentException e) {
            return Language.DEFAULT;
        }
    }

    private static ContactTopic topic(String value) {
        if (value == null) {
            return null;
        }
        String upper = value.strip().toUpperCase(Locale.ROOT);
        return Arrays.stream(ContactTopic.values()).filter(topic -> topic.name().equals(upper)).findFirst()
                .orElse(null);
    }
}
