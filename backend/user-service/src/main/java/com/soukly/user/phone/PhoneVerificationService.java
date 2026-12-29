package com.soukly.user.phone;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.internal.UserNotFoundException;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;
import com.soukly.user.registration.RegistrationValidator;

/**
 * Verification of the phone number by a one-time code (VER-01). A code has 6 digits, works {@code codeTtl} and dies
 * after {@code maxAttempts} wrong tries; a number, and an account, get at most {@code maxPerHour} codes an hour and
 * {@code maxPerDay} a day, one every {@code resendAfter}. Asking for a code to another number is how a verified member
 * changes their number: the new one replaces the old one only once its code is typed. Codes are never stored nor
 * logged, numbers are logged masked.
 */
@Service
public class PhoneVerificationService {

    private static final Logger log = LoggerFactory.getLogger(PhoneVerificationService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private final UserAccountRepository users;
    private final PhoneVerifications verifications;
    private final WhatsAppLinks links;
    private final WhatsAppLinkSettings linkSettings;
    private final OtpSender sender;
    private final OtpProperties properties;
    private final RegistrationValidator validator;
    private final Clock clock;

    PhoneVerificationService(UserAccountRepository users, PhoneVerifications verifications, WhatsAppLinks links,
            WhatsAppLinkSettings linkSettings, OtpSender sender, OtpProperties properties, RegistrationValidator validator, Clock clock) {
        this.users = users;
        this.verifications = verifications;
        this.links = links;
        this.linkSettings = linkSettings;
        this.sender = sender;
        this.properties = properties;
        this.validator = validator;
        this.clock = clock;
    }

    /**
     * Phone verification is offered in this environment: the WhatsApp link, or at least one channel that sends codes.
     */
    public boolean available() {
        return linkSettings.on() || sender.enabled();
    }

    @Transactional(readOnly = true)
    public PhoneVerificationResponses.Status status(UUID userId) {
        return statusOf(userId);
    }

    /** {@link #status(UUID)} inside the caller's transaction. */
    PhoneVerificationResponses.Status statusOf(UUID userId) {
        UserAccount account = active(userId);
        Instant now = clock.instant();
        return status(account, verifications.open(userId).filter(pending -> usable(pending, now)).orElse(null));
    }

    /**
     * Sends a code to {@code requestedPhone}, or to the current number when it is null.
     *
     * @param requestedChannel {@code null}: the first configured channel (WhatsApp, then SMS)
     */
    @Transactional
    public PhoneVerificationResponses.Status send(UUID userId, String requestedPhone, String requestedChannel) {
        if (!sender.enabled()) {
            throw new PhoneVerificationException.Unavailable();
        }
        UserAccount account = active(userId);
        List<FieldError> errors = new ArrayList<>();
        String phone = requestedPhone == null ? account.phoneE164()
                : validator.phone(requestedPhone, errors).orElse(null);
        OtpChannel channel = channel(requestedChannel, errors);
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        if (phone.equals(account.phoneE164()) && account.phoneVerified()) {
            throw new PhoneVerificationException.AlreadyVerified();
        }
        verifications.lock(userId, phone);
        if (verifications.verifiedElsewhere(phone, userId)) {
            log.info("User {} asked for a code to {}, verified by another account", userId, PhoneMask.mask(phone));
            throw new PhoneVerificationException.Taken();
        }
        Instant now = clock.instant();
        checkLimits(userId, phone, now);
        verifications.closeOpen(userId, now);
        UUID id = UUID.randomUUID();
        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        Instant expiresAt = now.plus(properties.codeTtl());
        verifications.insert(id, userId, phone, channel, hash(id, code), now, expiresAt);
        try {
            sender.send(channel, phone, code, account.preferredLanguage());
        } catch (OtpDeliveryException e) {
            // The transaction is rolled back: a code that never left does not count against the limits
            throw new PhoneVerificationException.DeliveryFailed();
        }
        log.info("Code {} sent to user {} by {}", id, userId, channel);
        return status(account, new PhoneVerifications.Pending(id, phone, channel, null, 0, now, expiresAt));
    }

    /** Checks the code typed: the number of the code becomes the verified number of the account. */
    @Transactional(noRollbackFor = PhoneVerificationException.class)
    public PhoneVerificationResponses.Status confirm(UUID userId, String code) {
        if (code == null || !code.strip().matches("\\d{6}")) {
            throw new InvalidRequestException(List.of(new FieldError("code", "code.invalid")));
        }
        UserAccount account = active(userId);
        verifications.lock(userId, null);
        Instant now = clock.instant();
        PhoneVerifications.Pending pending = verifications.open(userId)
                .orElseThrow(PhoneVerificationException.CodeExpired::new);
        if (!usable(pending, now)) {
            verifications.close(pending.id(), now);
            throw new PhoneVerificationException.CodeExpired();
        }
        if (!MessageDigest.isEqual(hash(pending.id(), code.strip()).getBytes(StandardCharsets.US_ASCII),
                pending.codeHash().getBytes(StandardCharsets.US_ASCII))) {
            int attempts = verifications.failedAttempt(pending.id());
            int left = Math.max(0, properties.maxAttempts() - attempts);
            if (left == 0) {
                verifications.close(pending.id(), now);
                log.info("Code {} of user {} no longer works after {} wrong tries", pending.id(), userId, attempts);
            }
            throw new PhoneVerificationException.CodeInvalid(left);
        }
        verifications.lock(userId, pending.phoneE164());
        verifications.close(pending.id(), now);
        if (verifications.verifiedElsewhere(pending.phoneE164(), userId)) {
            throw new PhoneVerificationException.Taken();
        }
        boolean changed = !pending.phoneE164().equals(account.phoneE164());
        account.verifyPhone(pending.phoneE164(), now);
        try {
            users.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            throw new PhoneVerificationException.Taken();
        }
        log.info("Phone of user {} verified{}", userId, changed ? ", it replaces the previous number" : "");
        return status(account, null);
    }

    private void checkLimits(UUID userId, String phone, Instant now) {
        List<Instant> byPhone = verifications.sentToPhoneSince(phone, now.minus(DAY));
        List<Instant> byUser = verifications.askedByUserSince(userId, now.minus(DAY));
        Optional<Instant> last = latest(byPhone, byUser);
        if (last.isPresent() && last.get().plus(properties.resendAfter()).isAfter(now)) {
            throw new PhoneVerificationException.Limited("code-too-soon",
                    Duration.between(now, last.get().plus(properties.resendAfter())));
        }
        Duration wait = Duration.ZERO;
        for (List<Instant> sent : List.of(byPhone, byUser)) {
            wait = max(wait, waitFor(sent, now, DAY, properties.maxPerDay()));
            wait = max(wait, waitFor(sent.stream().filter(at -> at.isAfter(now.minus(HOUR))).toList(), now, HOUR,
                    properties.maxPerHour()));
        }
        if (!wait.isZero()) {
            log.info("User {} reached the limit of codes for {}", userId, PhoneMask.mask(phone));
            throw new PhoneVerificationException.Limited("code-limit-reached", wait);
        }
    }

    /** How long until one of {@code sent} (oldest first, inside {@code window}) leaves the window, when at the limit. */
    private static Duration waitFor(List<Instant> sent, Instant now, Duration window, int max) {
        if (sent.size() < max) {
            return Duration.ZERO;
        }
        return Duration.between(now, sent.get(sent.size() - max).plus(window));
    }

    private static Optional<Instant> latest(List<Instant> first, List<Instant> second) {
        Instant a = first.isEmpty() ? null : first.getLast();
        Instant b = second.isEmpty() ? null : second.getLast();
        if (a == null) {
            return Optional.ofNullable(b);
        }
        return Optional.of(b == null || a.isAfter(b) ? a : b);
    }

    private static Duration max(Duration a, Duration b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    private boolean usable(PhoneVerifications.Pending pending, Instant now) {
        return pending.expiresAt().isAfter(now) && pending.attempts() < properties.maxAttempts();
    }

    private OtpChannel channel(String requested, List<FieldError> errors) {
        if (requested == null) {
            return sender.channels().iterator().next();
        }
        try {
            OtpChannel channel = OtpChannel.valueOf(requested);
            if (sender.channels().contains(channel)) {
                return channel;
            }
        } catch (IllegalArgumentException e) {
            // Reported below
        }
        errors.add(new FieldError("channel", "channel.invalid"));
        return null;
    }

    private PhoneVerificationResponses.Status status(UserAccount account, PhoneVerifications.Pending pending) {
        PhoneVerificationResponses.Pending waiting = pending == null ? null
                : new PhoneVerificationResponses.Pending(PhoneMask.mask(pending.phoneE164()),
                        !pending.phoneE164().equals(account.phoneE164()), pending.channel(), pending.expiresAt(),
                        pending.createdAt().plus(properties.resendAfter()));
        OtpProperties.WhatsAppLink whatsappLink = linkSettings.current();
        Instant now = clock.instant();
        PhoneVerificationResponses.Link link = !whatsappLink.configured() ? null
                : links.open(account.id()).filter(open -> open.usable(now))
                        .map(open -> new PhoneVerificationResponses.Link(PhoneMask.mask(open.phoneE164()),
                                !open.phoneE164().equals(account.phoneE164()), open.code(), open.expiresAt()))
                        .orElse(null);
        return new PhoneVerificationResponses.Status(available(), List.copyOf(sender.channels()),
                account.phoneE164(), account.phoneVerified(), account.phoneVerifiedAt(), waiting,
                whatsappLink.configured() ? whatsappLink.digits() : null, link);
    }

    private UserAccount active(UUID userId) {
        return users.findById(userId).filter(account -> account.status() == AccountStatus.ACTIVE)
                .orElseThrow(UserNotFoundException::new);
    }

    /** SHA-256 of the row id and the code, in hex: the id salts the 10⁶ possible codes. */
    private static String hash(UUID id, String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((id + ":" + code).getBytes(StandardCharsets.US_ASCII));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
