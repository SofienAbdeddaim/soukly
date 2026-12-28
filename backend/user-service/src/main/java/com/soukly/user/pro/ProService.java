package com.soukly.user.pro;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.internal.UserNotFoundException;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;

/**
 * Pro profile of the signed-in account (PRO-01): the pro form, the address of the shop page, the badge request and
 * the way back to a private account. Every change that listing-service shows writes {@code user.pro-updated}.
 */
@Service
@EnableConfigurationProperties(ProProperties.class)
public class ProService {

    private static final Logger log = LoggerFactory.getLogger(ProService.class);

    /** Slugs tried, {@code auto-sfax}, {@code auto-sfax-2}..., before giving up. */
    private static final int MAX_SLUG_TRIES = 50;

    private final ProProfileRepository pros;
    private final UserAccountRepository users;
    private final ProValidator validator;
    private final ProInvites invites;
    private final BadgeHistory history;
    private final ProEvents events;
    private final ListingCounts listings;
    private final PhoneVerification phones;
    private final OwnerAlerts alerts;
    private final ProProperties properties;
    private final Clock clock;

    ProService(ProProfileRepository pros, UserAccountRepository users, ProValidator validator, ProInvites invites,
            BadgeHistory history, ProEvents events, ListingCounts listings, PhoneVerification phones,
            OwnerAlerts alerts, ProProperties properties, Clock clock) {
        this.pros = pros;
        this.users = users;
        this.validator = validator;
        this.invites = invites;
        this.history = history;
        this.events = events;
        this.listings = listings;
        this.phones = phones;
        this.alerts = alerts;
        this.properties = properties;
        this.clock = clock;
    }

    /** @throws ProException.NotFound the account is not a pro (never was, or went back to private) */
    @Transactional(readOnly = true)
    public ProResponses.Own get(UUID userId) {
        UserAccount account = active(userId);
        ProProfile pro = pros.findById(userId).filter(ProProfile::active).orElseThrow(ProException.NotFound::new);
        return own(account, pro, listings.published(userId));
    }

    /**
     * Creates the pro profile or replaces its details. The first save picks the address of the shop page from the
     * business name; a {@code slug} that differs from the current one changes it, at most once per
     * {@link ProProperties#slugChangeInterval()}.
     *
     * @throws InvalidRequestException with every invalid field ({@code slug.taken}, {@code slug.too-soon},
     *                                 {@code inviteCode.invalid} among them)
     */
    @Transactional
    public ProResponses.Own save(UUID userId, ProRequests.Save body) {
        UserAccount account = active(userId);
        ProDetails details = validator.details(userId, body);
        Instant now = clock.instant();
        ProProfile pro = pros.findById(userId).orElse(null);
        boolean invited = body.inviteCode() != null && !body.inviteCode().isBlank();
        if (invited && !invites.use(body.inviteCode().strip(), userId, now)) {
            throw new InvalidRequestException(List.of(new FieldError("inviteCode", "inviteCode.invalid")));
        }
        boolean review = false;
        if (pro == null) {
            String requested = ProValidator.text(body.slug());
            String slug = requested == null ? freeSlug(Slugs.of(details.businessName())) : checkedSlug(requested);
            pro = pros.save(ProProfile.create(userId, slug, details, invited, now));
            history.record(userId, invited ? BadgeHistory.Action.PROFILE_APPROVED
                    : BadgeHistory.Action.PROFILE_REQUESTED, invited ? "invite" : null, userId, now);
            review = !invited;
            log.info(invited ? "User {} became a pro through an invite link" : "User {} asked to become a pro",
                    userId);
        } else {
            if (!pro.active()) {
                pro.reopen(now);
                log.info("User {} reopened their shop", userId);
            }
            if (pro.approval() != ProfileApproval.APPROVED && invited) {
                pro.approveProfile(null, now);
                history.record(userId, BadgeHistory.Action.PROFILE_APPROVED, "invite", userId, now);
            } else if (pro.approval() == ProfileApproval.DECLINED) {
                pro.resubmit(now);
                history.record(userId, BadgeHistory.Action.PROFILE_REQUESTED, null, userId, now);
                review = true;
                log.info("User {} sent their pro profile again", userId);
            }
            if (pro.update(details, now)) {
                history.record(userId, BadgeHistory.Action.RESET, "details-changed", userId, now);
                log.info("Badge of user {} reset: business name or registration number changed", userId);
            }
            String requested = ProValidator.text(body.slug());
            if (requested != null && !requested.equals(pro.slug())) {
                Instant allowedFrom = slugChangeAllowedFrom(pro);
                if (allowedFrom != null && now.isBefore(allowedFrom)) {
                    throw new InvalidRequestException(List.of(new FieldError("slug", "slug.too-soon")));
                }
                pro.changeSlug(checkedSlug(requested), now);
            }
        }
        try {
            pros.flush();
        } catch (DataIntegrityViolationException e) {
            // Another business took the same address at the same moment
            throw new InvalidRequestException(List.of(new FieldError("slug", "slug.taken")));
        }
        events.updated(pro, now);
        if (review) {
            alerts.requested(OwnerAlerts.PROFILE, pro);
        }
        return own(account, pro, listings.published(userId));
    }

    /**
     * Sends the badge request to the owners: needs a registration number, at least one published listing and, once
     * phone verification can send codes here (VER-01), a verified phone number.
     *
     * @throws ProException.BadgeNotAllowed with the unmet condition
     */
    @Transactional
    public ProResponses.Own requestBadge(UUID userId) {
        UserAccount account = active(userId);
        ProProfile pro = pros.findById(userId).filter(ProProfile::active).orElseThrow(ProException.NotFound::new);
        switch (pro.badgeStatus()) {
            case REQUESTED -> throw new ProException.BadgeNotAllowed("badge-already-requested");
            case VERIFIED -> throw new ProException.BadgeNotAllowed("badge-already-verified");
            case NONE, REFUSED -> {
                // allowed
            }
        }
        if (!pro.open()) {
            throw new ProException.BadgeNotAllowed("profile-not-approved");
        }
        if (pro.registrationNumber() == null) {
            throw new ProException.BadgeNotAllowed("registration-number-required");
        }
        if (phones.required() && !phones.isVerified(account)) {
            throw new ProException.BadgeNotAllowed("phone-verification-required");
        }
        OptionalLong published = listings.published(userId);
        if (published.isEmpty()) {
            throw new ProException.ListingsUnavailable();
        }
        if (published.getAsLong() < 1) {
            throw new ProException.BadgeNotAllowed("published-listing-required");
        }
        Instant now = clock.instant();
        pro.requestBadge(now);
        history.record(userId, BadgeHistory.Action.REQUESTED, null, userId, now);
        log.info("User {} asked for the Verified pro badge", userId);
        alerts.requested(OwnerAlerts.BADGE, pro);
        return own(account, pro, published);
    }

    /** Back to a private account: the shop page answers 410, the listings show the display name again. */
    @Transactional
    public void close(UUID userId) {
        active(userId);
        ProProfile pro = pros.findById(userId).filter(ProProfile::active).orElseThrow(ProException.NotFound::new);
        Instant now = clock.instant();
        boolean wasVerified = pro.verified();
        pro.close(now);
        if (wasVerified) {
            history.record(userId, BadgeHistory.Action.RESET, "closed", userId, now);
        }
        events.updated(pro, now);
        log.info("User {} went back to a private account", userId);
    }

    /**
     * The public shop page.
     *
     * @throws ProException.NotFound unknown address
     * @throws ProException.Gone     the pro went back to a private account, or the account is not active
     */
    @Transactional(readOnly = true)
    public ProResponses.Public shop(String slug) {
        if (slug == null || slug.length() > 60 || !slug.matches(Slugs.PATTERN)) {
            throw new ProException.NotFound();
        }
        ProProfile pro = pros.findBySlug(slug).orElseThrow(ProException.NotFound::new);
        UserAccount account = users.findById(pro.userId()).orElseThrow(ProException.Gone::new);
        if (pro.active() && pro.approval() != ProfileApproval.APPROVED) {
            // Never public yet
            throw new ProException.NotFound();
        }
        if (!pro.open() || account.status() != AccountStatus.ACTIVE || account.suspendedAt(clock.instant())) {
            throw new ProException.Gone();
        }
        return ProResponses.Public.of(pro, account.createdAt(), account.phoneVerified(), properties);
    }

    /**
     * Public URL of the logo of an open shop, shown beside the name of its owner in the chat; empty for a private
     * account, a closed shop or a shop without logo.
     */
    @Transactional(readOnly = true)
    public Optional<String> shopLogoUrl(UUID userId) {
        return pros.findById(userId).filter(ProProfile::open).map(ProProfile::logoKey).map(properties::logoUrl);
    }

    /** Expiry of a valid invite link. */
    @Transactional(readOnly = true)
    public ProResponses.InviteCheck checkInvite(String code) {
        return invites.valid(code, clock.instant()).map(ProResponses.InviteCheck::new)
                .orElseThrow(ProException.NotFound::new);
    }

    private ProResponses.Own own(UserAccount account, ProProfile pro, OptionalLong published) {
        ProResponses.BadgeChecks checks = new ProResponses.BadgeChecks(pro.registrationNumber() != null,
                published.isPresent() ? published.getAsLong() > 0 : null,
                phones.required() ? phones.isVerified(account) : null);
        return new ProResponses.Own(pro.slug(), pro.businessName(), pro.businessType(), pro.governorateCode(),
                pro.delegationCode(), pro.logoKey(), properties.logoUrl(pro.logoKey()), pro.description(),
                pro.openingHours(), pro.websiteUrl(), pro.facebookUrl(), pro.registrationNumber(), pro.badgeStatus(),
                pro.badgeRequestedAt(), pro.refuseReason(), slugChangeAllowedFrom(pro), checks, pro.approval(),
                pro.approvalRequestedAt(), pro.declineReason());
    }

    /** {@code null} when the address may change now. */
    private Instant slugChangeAllowedFrom(ProProfile pro) {
        if (pro.slugChangedAt() == null) {
            return null;
        }
        Instant from = pro.slugChangedAt().plus(properties.slugChangeInterval());
        return from.isAfter(clock.instant()) ? from : null;
    }

    private String checkedSlug(String requested) {
        if (!Slugs.isValid(requested)) {
            throw new InvalidRequestException(List.of(new FieldError("slug", "slug.invalid")));
        }
        if (pros.existsBySlug(requested)) {
            throw new InvalidRequestException(List.of(new FieldError("slug", "slug.taken")));
        }
        return requested;
    }

    private String freeSlug(String base) {
        if (!pros.existsBySlug(base)) {
            return base;
        }
        for (int number = 2; number <= MAX_SLUG_TRIES; number++) {
            String candidate = Slugs.numbered(base, number);
            if (!pros.existsBySlug(candidate)) {
                return candidate;
            }
        }
        return Slugs.numbered(base, (int) (Math.random() * 1_000_000));
    }

    private UserAccount active(UUID userId) {
        return users.findById(userId).filter(account -> account.status() == AccountStatus.ACTIVE)
                .orElseThrow(UserNotFoundException::new);
    }
}
