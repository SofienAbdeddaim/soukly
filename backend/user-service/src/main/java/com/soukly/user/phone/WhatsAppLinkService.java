package com.soukly.user.phone;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.Language;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.internal.UserNotFoundException;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;
import com.soukly.user.registration.RegistrationValidator;

/**
 * Phone verification by a WhatsApp message from the member, the free way: Soukly shows a short code
 * ({@code SK-7KQ2M9}), the member sends it from their WhatsApp to the Soukly number (the {@code wa.me} link fills the
 * message in), and the Cloud API webhook says which number wrote. That number becomes verified when it is the number
 * the code was asked for. Incoming messages cost nothing; the optional reply is a free-form message inside the
 * customer service window.
 *
 * <p>The code is not a secret: only the number it was asked for can use it, and WhatsApp, not the member, says which
 * number sent the message.
 */
@Service
public class WhatsAppLinkService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppLinkService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    /** No 0, O, 1, I nor L, which people mix up when they type a code by hand. */
    private static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    /** The code anywhere in the message, whatever the case, the dash optional ({@code sk 7kq2m9} works too). */
    private static final Pattern CODE = Pattern.compile("(?<![A-Z0-9])SK[-\\s]?([2-9A-HJKMNP-Z]{6})(?![A-Z0-9])",
            Pattern.CASE_INSENSITIVE);
    private static final Duration DAY = Duration.ofDays(1);

    private final UserAccountRepository users;
    private final WhatsAppLinks links;
    private final PhoneVerifications verifications;
    private final PhoneVerificationService service;
    private final WhatsAppLinkSettings settings;
    private final RegistrationValidator validator;
    private final Clock clock;

    WhatsAppLinkService(UserAccountRepository users, WhatsAppLinks links, PhoneVerifications verifications,
            PhoneVerificationService service, WhatsAppLinkSettings settings, RegistrationValidator validator,
            Clock clock) {
        this.users = users;
        this.links = links;
        this.verifications = verifications;
        this.service = service;
        this.settings = settings;
        this.validator = validator;
        this.clock = clock;
    }

    /** What to answer in WhatsApp: a key of {@code otp/messages}, in the language of the account. */
    record Reply(String phoneE164, String messageKey, Language language) {
    }

    /**
     * A code for {@code requestedPhone}, or for the current number when it is null. Asking again for the same number
     * gives the same code while it works, so that tapping twice does not break the message already sent.
     */
    @Transactional
    public PhoneVerificationResponses.Status start(UUID userId, String requestedPhone) {
        OtpProperties.WhatsAppLink current = settings.current();
        if (!current.configured()) {
            throw new PhoneVerificationException.Unavailable();
        }
        UserAccount account = users.findById(userId).filter(found -> found.status() == AccountStatus.ACTIVE)
                .orElseThrow(UserNotFoundException::new);
        List<FieldError> errors = new ArrayList<>();
        String phone = requestedPhone == null ? account.phoneE164()
                : validator.phone(requestedPhone, errors).orElse(null);
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        if (phone.equals(account.phoneE164()) && account.phoneVerified()) {
            throw new PhoneVerificationException.AlreadyVerified();
        }
        verifications.lock(userId, phone);
        if (verifications.verifiedElsewhere(phone, userId)) {
            log.info("User {} asked for a WhatsApp code for {}, verified by another account", userId,
                    PhoneMask.mask(phone));
            throw new PhoneVerificationException.Taken();
        }
        Instant now = clock.instant();
        Optional<WhatsAppLinks.Link> open = links.open(userId);
        if (open.isPresent() && open.get().usable(now) && open.get().phoneE164().equals(phone)) {
            return service.statusOf(userId);
        }
        List<Instant> asked = links.askedByUserSince(userId, now.minus(DAY));
        if (asked.size() >= current.maxPerDay()) {
            throw new PhoneVerificationException.Limited("code-limit-reached",
                    Duration.between(now, asked.get(asked.size() - current.maxPerDay()).plus(DAY)));
        }
        links.closeOpen(userId, now);
        insert(userId, phone, now, now.plus(current.ttl()));
        log.info("WhatsApp code asked by user {}", userId);
        return service.statusOf(userId);
    }

    private void insert(UUID userId, String phone, Instant now, Instant expiresAt) {
        for (int attempt = 1;; attempt++) {
            try {
                links.insert(new WhatsAppLinks.Link(UUID.randomUUID(), userId, phone, newCode(), now, expiresAt,
                        null));
                return;
            } catch (DuplicateKeyException e) {
                // One chance in about 10⁹ per code alive: draw another one
                if (attempt == 3) {
                    throw e;
                }
            }
        }
    }

    /**
     * A WhatsApp message received by the Soukly number.
     *
     * @param fromDigits the number that sent it, as WhatsApp gives it ({@code 21620123456})
     * @return what to answer, empty to stay silent
     */
    @Transactional
    public Optional<Reply> receive(String fromDigits, String text) {
        Optional<String> code = code(text);
        if (code.isEmpty()) {
            log.info("WhatsApp message without a code, ignored");
            return Optional.empty();
        }
        if (fromDigits == null || !fromDigits.matches("\\d{8,15}")) {
            // A member who hides their number behind a WhatsApp username: nothing to verify
            log.info("WhatsApp code {} sent without a phone number, ignored", code.get());
            return Optional.empty();
        }
        String from = "+" + fromDigits;
        Instant now = clock.instant();
        Optional<WhatsAppLinks.Link> found = links.lockByCode(code.get());
        if (found.isEmpty()) {
            log.info("Unknown WhatsApp code from {}", PhoneMask.mask(from));
            return Optional.of(new Reply(from, "otp.whatsapp.expired", null));
        }
        WhatsAppLinks.Link link = found.get();
        if (link.closedAt() != null) {
            // Already used (Meta may deliver a message twice), or replaced by a newer code
            return Optional.empty();
        }
        Optional<UserAccount> owner = users.findById(link.userId())
                .filter(account -> account.status() == AccountStatus.ACTIVE);
        if (owner.isEmpty()) {
            links.close(link.id(), now);
            return Optional.empty();
        }
        UserAccount account = owner.get();
        Language language = account.preferredLanguage();
        if (!link.usable(now)) {
            links.close(link.id(), now);
            return Optional.of(new Reply(from, "otp.whatsapp.expired", language));
        }
        if (!link.phoneE164().equals(from)) {
            log.info("WhatsApp code {} of user {} sent from another number", link.id(), link.userId());
            return Optional.of(new Reply(from, "otp.whatsapp.other-number", language));
        }
        verifications.lock(account.id(), from);
        links.close(link.id(), now);
        if (verifications.verifiedElsewhere(from, account.id())) {
            return Optional.of(new Reply(from, "otp.whatsapp.taken", language));
        }
        boolean changed = !from.equals(account.phoneE164());
        account.verifyPhone(from, now);
        try {
            users.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            return Optional.of(new Reply(from, "otp.whatsapp.taken", language));
        }
        verifications.closeOpen(account.id(), now);
        log.info("Phone of user {} verified by WhatsApp message{}", account.id(),
                changed ? ", it replaces the previous number" : "");
        return Optional.of(new Reply(from, "otp.whatsapp.verified", language));
    }

    /** The code of a message, {@code SK-7KQ2M9}, whatever the member did to its case or dash. */
    static Optional<String> code(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher matcher = CODE.matcher(text);
        return matcher.find() ? Optional.of("SK-" + matcher.group(1).toUpperCase(java.util.Locale.ROOT))
                : Optional.empty();
    }

    private static String newCode() {
        StringBuilder code = new StringBuilder("SK-");
        for (int i = 0; i < 6; i++) {
            code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }
}
