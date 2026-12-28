package com.soukly.user.pro;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.mail.AccountMail;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;

/**
 * The "Pros" tab of the owners of Soukly (PRO-01): the badge requests with the registration number to check by hand
 * (call, public RNE registry; no document is stored), the decisions, emailed to the pro in their language, and the
 * invite links. Every decision is kept in {@code pro_badge_events}.
 */
@Service
class ProAdminService {

    private static final Logger log = LoggerFactory.getLogger(ProAdminService.class);

    static final int MAX_ITEMS = 200;

    private final ProProfileRepository pros;
    private final UserAccountRepository users;
    private final ProValidator validator;
    private final ProInvites invites;
    private final BadgeHistory history;
    private final ProEvents events;
    private final ApplicationEventPublisher mails;
    private final ProProperties properties;
    private final Clock clock;

    ProAdminService(ProProfileRepository pros, UserAccountRepository users, ProValidator validator,
            ProInvites invites, BadgeHistory history, ProEvents events, ApplicationEventPublisher mails,
            ProProperties properties, Clock clock) {
        this.pros = pros;
        this.users = users;
        this.validator = validator;
        this.invites = invites;
        this.history = history;
        this.events = events;
        this.mails = mails;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * @param status   badge of the approved profiles: {@code REQUESTED} (oldest first), {@code VERIFIED},
     *                 {@code REFUSED}, {@code NONE}; or {@code null} for every profile not closed (last changed first)
     * @param approval {@code PENDING} (oldest request first, the review queue), {@code APPROVED} or {@code DECLINED};
     *                 wins over {@code status}
     */
    @Transactional(readOnly = true)
    ProResponses.AdminList list(String status, String approval) {
        List<ProProfile> found;
        if (approval != null && !approval.isBlank()) {
            ProfileApproval wanted;
            try {
                wanted = ProfileApproval.valueOf(approval);
            } catch (IllegalArgumentException e) {
                throw new InvalidRequestException(List.of(new FieldError("approval", "approval.invalid")));
            }
            found = pros.findByApprovalAndClosedAtIsNullOrderByApprovalRequestedAtAsc(wanted, Limit.of(MAX_ITEMS));
        } else if (status == null || status.isBlank()) {
            found = pros.findByClosedAtIsNullOrderByUpdatedAtDesc(Limit.of(MAX_ITEMS));
        } else {
            BadgeStatus badge;
            try {
                badge = BadgeStatus.valueOf(status);
            } catch (IllegalArgumentException e) {
                throw new InvalidRequestException(List.of(new FieldError("status", "status.invalid")));
            }
            found = pros.findByBadgeStatusAndApprovalAndClosedAtIsNullOrderByBadgeRequestedAtAsc(badge,
                    ProfileApproval.APPROVED, Limit.of(MAX_ITEMS));
        }
        Map<UUID, UserAccount> accounts = users.findAllById(found.stream().map(ProProfile::userId).toList()).stream()
                .collect(Collectors.toMap(UserAccount::id, Function.identity()));
        return new ProResponses.AdminList(found.stream()
                .filter(pro -> accounts.containsKey(pro.userId())
                        && accounts.get(pro.userId()).status() == AccountStatus.ACTIVE)
                .map(pro -> admin(pro, accounts.get(pro.userId())))
                .toList());
    }

    /** Opens the shop of a pending pro profile, and tells the pro. */
    @Transactional
    ProResponses.Admin approveProfile(UUID ownerId, UUID userId) {
        Decided decided = load(userId);
        if (decided.pro().approval() != ProfileApproval.PENDING) {
            throw new ProException.DecisionNotAllowed("profile-not-pending");
        }
        Instant now = clock.instant();
        decided.pro().approveProfile(ownerId, now);
        history.record(userId, BadgeHistory.Action.PROFILE_APPROVED, null, ownerId, now);
        events.updated(decided.pro(), now);
        UserAccount account = decided.account();
        mails.publishEvent(new AccountMail.ProProfileApproved(userId, account.email(), account.displayName(),
                account.preferredLanguage(), decided.pro().businessName(), decided.pro().slug()));
        log.info("Owner {} approved the pro profile of user {}", ownerId, userId);
        return admin(decided.pro(), account);
    }

    /** Declines a pending pro profile with a reason, emailed to the pro; the shop stays hidden. */
    @Transactional
    ProResponses.Admin declineProfile(UUID ownerId, UUID userId, ProRequests.Decision body) {
        String reason = validator.reason(body);
        Decided decided = load(userId);
        if (decided.pro().approval() != ProfileApproval.PENDING) {
            throw new ProException.DecisionNotAllowed("profile-not-pending");
        }
        Instant now = clock.instant();
        decided.pro().declineProfile(ownerId, reason, now);
        history.record(userId, BadgeHistory.Action.PROFILE_DECLINED, reason, ownerId, now);
        UserAccount account = decided.account();
        mails.publishEvent(new AccountMail.ProProfileDeclined(userId, account.email(), account.displayName(),
                account.preferredLanguage(), decided.pro().businessName(), reason));
        log.info("Owner {} declined the pro profile of user {}", ownerId, userId);
        return admin(decided.pro(), account);
    }

    @Transactional
    ProResponses.Admin approve(UUID ownerId, UUID userId) {
        Decided decided = load(userId);
        if (decided.pro().badgeStatus() != BadgeStatus.REQUESTED) {
            throw new ProException.DecisionNotAllowed("badge-not-requested");
        }
        Instant now = clock.instant();
        decided.pro().approve(ownerId, now);
        history.record(userId, BadgeHistory.Action.APPROVED, null, ownerId, now);
        events.updated(decided.pro(), now);
        UserAccount account = decided.account();
        mails.publishEvent(new AccountMail.ProBadgeApproved(userId, account.email(), account.displayName(),
                account.preferredLanguage(), decided.pro().businessName(), decided.pro().slug()));
        log.info("Owner {} approved the badge of user {}", ownerId, userId);
        return admin(decided.pro(), account);
    }

    @Transactional
    ProResponses.Admin refuse(UUID ownerId, UUID userId, ProRequests.Decision body) {
        String reason = validator.reason(body);
        Decided decided = load(userId);
        if (decided.pro().badgeStatus() != BadgeStatus.REQUESTED) {
            throw new ProException.DecisionNotAllowed("badge-not-requested");
        }
        Instant now = clock.instant();
        decided.pro().refuse(ownerId, reason, now);
        history.record(userId, BadgeHistory.Action.REFUSED, reason, ownerId, now);
        UserAccount account = decided.account();
        mails.publishEvent(new AccountMail.ProBadgeRefused(userId, account.email(), account.displayName(),
                account.preferredLanguage(), decided.pro().businessName(), reason));
        log.info("Owner {} refused the badge of user {}", ownerId, userId);
        return admin(decided.pro(), account);
    }

    @Transactional
    ProResponses.Admin withdraw(UUID ownerId, UUID userId, ProRequests.Decision body) {
        String reason = validator.reason(body);
        Decided decided = load(userId);
        if (decided.pro().badgeStatus() != BadgeStatus.VERIFIED) {
            throw new ProException.DecisionNotAllowed("badge-not-verified");
        }
        Instant now = clock.instant();
        decided.pro().withdraw(ownerId, now);
        history.record(userId, BadgeHistory.Action.WITHDRAWN, reason, ownerId, now);
        events.updated(decided.pro(), now);
        UserAccount account = decided.account();
        mails.publishEvent(new AccountMail.ProBadgeWithdrawn(userId, account.email(), account.displayName(),
                account.preferredLanguage(), decided.pro().businessName(), reason));
        log.info("Owner {} withdrew the badge of user {}", ownerId, userId);
        return admin(decided.pro(), account);
    }

    @Transactional
    ProResponses.Invite invite(UUID ownerId) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.inviteTtl());
        String code = invites.create(ownerId, now, expiresAt);
        log.info("Owner {} created a pro invite link", ownerId);
        return new ProResponses.Invite(code, "account/pro/join?code=" + code, expiresAt);
    }

    private Decided load(UUID userId) {
        ProProfile pro = pros.findById(userId).filter(ProProfile::active).orElseThrow(ProException.NotFound::new);
        UserAccount account = users.findById(userId).filter(a -> a.status() == AccountStatus.ACTIVE)
                .orElseThrow(ProException.Gone::new);
        return new Decided(pro, account);
    }

    private ProResponses.Admin admin(ProProfile pro, UserAccount account) {
        return new ProResponses.Admin(pro.userId(), account.displayName(), account.email(), account.phoneE164(),
                account.phoneVerified(),
                ProResponses.memberSince(account.createdAt()), pro.slug(), pro.businessName(), pro.businessType(),
                pro.governorateCode(), pro.delegationCode(), properties.logoUrl(pro.logoKey()), pro.websiteUrl(),
                pro.facebookUrl(), pro.registrationNumber(), pro.badgeStatus(), pro.badgeRequestedAt(),
                pro.decidedAt(), pro.refuseReason(), pro.createdAt(), pro.approval(), pro.approvalRequestedAt(),
                pro.approvalDecidedAt(), pro.declineReason());
    }

    private record Decided(ProProfile pro, UserAccount account) {
    }
}
