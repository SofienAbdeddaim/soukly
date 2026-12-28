package com.soukly.user.moderation;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.common.event.UserEventEnvelope;
import com.soukly.common.event.UserEvents;
import com.soukly.common.event.UserSuspendedData;
import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.mail.AccountMail;
import com.soukly.user.outbox.Outbox;
import com.soukly.user.owner.OwnerAccounts;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;
import com.soukly.user.session.SessionRevocation;

/**
 * Suspension and warning of an account by the owners of Soukly (ADM-02).
 *
 * <ul>
 * <li>A suspension signs the member out of every device, and {@code user.suspended} makes listing-service hide their
 * listings and messaging-service refuse their messages. The access tokens already issued stay valid until they
 * expire (15 min at most), but every other service refuses them in the meantime through the event.</li>
 * <li>A timed suspension ends by itself: login works again at its end date, and the job sends
 * {@code user.reinstated}, which brings back the listings that did not expire.</li>
 * <li>The reason the owner writes is never shown to the member nor sent in an event.</li>
 * </ul>
 */
@Service
public class AccountModeration {

    private static final Logger log = LoggerFactory.getLogger(AccountModeration.class);

    static final int REASON_MAX = 500;
    private static final int HISTORY_SIZE = 50;

    private final UserAccountRepository users;
    private final AccountModerationRepository repository;
    private final OwnerAccounts owners;
    private final SessionRevocation sessions;
    private final Outbox outbox;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    AccountModeration(UserAccountRepository users, AccountModerationRepository repository, OwnerAccounts owners,
            SessionRevocation sessions, Outbox outbox, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.repository = repository;
        this.owners = owners;
        this.sessions = sessions;
        this.outbox = outbox;
        this.events = events;
        this.clock = clock;
    }

    /** The member page of the admin area. */
    @Transactional(readOnly = true)
    public ModerationResponses.Member member(UUID userId) {
        UserAccount account = existing(userId);
        return ModerationResponses.Member.of(account, owners.isOwner(account), clock.instant(),
                repository.history(userId, HISTORY_SIZE));
    }

    /**
     * @param conversationId the reported conversation the decision was taken from, or {@code null}
     * @throws ModerationException.MemberNotFound unknown or deleted account
     * @throws ModerationException.NotAllowed     an owner
     * @throws InvalidRequestException            reason missing or too long, duration missing
     */
    @Transactional
    public ModerationResponses.Member suspend(UUID actorId, UUID userId, SuspensionDuration duration, String reason,
            UUID conversationId) {
        String text = reason(reason, duration == null);
        UserAccount account = lockedEditable(userId);
        Instant now = clock.instant();
        Instant until = duration.endFrom(now);
        account.suspend(until, text, now);
        int revoked = sessions.revokeAll(userId);
        outbox.write(new UserEventEnvelope<>(UUID.randomUUID(), UserEvents.SUSPENDED, UserEvents.SCHEMA_VERSION, now,
                userId, new UserSuspendedData(until)));
        repository.record(userId, actorId, ModerationAction.SUSPEND, text, until, conversationId, now);
        events.publishEvent(new AccountMail.AccountSuspended(userId, account.email(), account.displayName(),
                account.preferredLanguage(), until));
        log.info("User {} suspended by owner {} ({}), {} session token(s) revoked", userId, actorId, duration,
                revoked);
        return ModerationResponses.Member.of(account, false, now, repository.history(userId, HISTORY_SIZE));
    }

    /**
     * Lifts a suspension before its end.
     *
     * @throws ModerationException.NotAllowed {@code not-suspended}
     */
    @Transactional
    public ModerationResponses.Member lift(UUID actorId, UUID userId) {
        UserAccount account = lockedEditable(userId);
        if (!account.hasSuspension()) {
            throw new ModerationException.NotAllowed("not-suspended");
        }
        Instant now = clock.instant();
        reinstate(account, actorId, ModerationAction.LIFT, now);
        log.info("Suspension of user {} lifted by owner {}", userId, actorId);
        return ModerationResponses.Member.of(account, false, now, repository.history(userId, HISTORY_SIZE));
    }

    /** Emails the member that their messages were reported (ADM-02 "Warn"). */
    @Transactional
    public ModerationResponses.Member warn(UUID actorId, UUID userId, UUID conversationId) {
        UserAccount account = lockedEditable(userId);
        Instant now = clock.instant();
        repository.record(userId, actorId, ModerationAction.WARN, null, null, conversationId, now);
        events.publishEvent(new AccountMail.MessagesReported(userId, account.email(), account.displayName(),
                account.preferredLanguage()));
        log.info("User {} warned by owner {}", userId, actorId);
        return ModerationResponses.Member.of(account, false, now, repository.history(userId, HISTORY_SIZE));
    }

    /** Accounts whose timed suspension ended, for {@link ReinstatementJob}. */
    @Transactional(readOnly = true)
    public List<UUID> endedSuspensions(int batchSize) {
        return repository.endedSuspensions(clock.instant(), batchSize);
    }

    /** Ends the suspension of the account if its end date passed; each account in its own transaction. */
    @Transactional
    public boolean reinstateIfEnded(UUID userId) {
        if (!repository.lock(userId)) {
            return false;
        }
        UserAccount account = users.findById(userId).orElse(null);
        Instant now = clock.instant();
        if (account == null || !account.hasSuspension() || account.suspendedAt(now)) {
            // Lifted, or suspended again for longer, since it was listed
            return false;
        }
        reinstate(account, null, ModerationAction.REINSTATE, now);
        log.info("Suspension of user {} ended", userId);
        return true;
    }

    private void reinstate(UserAccount account, UUID actorId, ModerationAction action, Instant now) {
        account.reinstate(now);
        users.saveAndFlush(account);
        outbox.write(new UserEventEnvelope<>(UUID.randomUUID(), UserEvents.REINSTATED, UserEvents.SCHEMA_VERSION, now,
                account.id(), Map.of()));
        repository.record(account.id(), actorId, action, null, null, null, now);
    }

    private UserAccount existing(UUID userId) {
        return users.findById(userId).filter(account -> account.status() != AccountStatus.DELETED)
                .orElseThrow(ModerationException.MemberNotFound::new);
    }

    /** The account, locked; never an owner, who cannot be suspended nor warned (the caller included). */
    private UserAccount lockedEditable(UUID userId) {
        if (!repository.lock(userId)) {
            throw new ModerationException.MemberNotFound();
        }
        UserAccount account = existing(userId);
        if (owners.isOwner(account)) {
            throw new ModerationException.NotAllowed("cannot-moderate-owner");
        }
        return account;
    }

    private static String reason(String reason, boolean durationMissing) {
        List<FieldError> errors = new ArrayList<>();
        String text = reason == null ? "" : reason.strip();
        if (text.isEmpty()) {
            errors.add(new FieldError("reason", "reason.required"));
        } else if (text.length() > REASON_MAX) {
            errors.add(new FieldError("reason", "reason.length"));
        }
        if (durationMissing) {
            errors.add(new FieldError("duration", "duration.required"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        return text;
    }
}
