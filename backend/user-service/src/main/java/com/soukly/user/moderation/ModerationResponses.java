package com.soukly.user.moderation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.soukly.user.account.UserAccount;

/** Bodies of the account moderation endpoints (ADM-02), for the owners only. */
public final class ModerationResponses {

    private ModerationResponses() {
    }

    /**
     * The member page of the admin area.
     *
     * @param owner      an owner of Soukly: cannot be suspended nor warned
     * @param suspension the current suspension, {@code null} when the account is not suspended
     * @param history    the decisions about the account, newest first
     */
    public record Member(UUID id, String displayName, String email, String phone, boolean phoneVerified,
            Instant memberSince, boolean owner, Suspension suspension, List<Action> history) {

        static Member of(UserAccount account, boolean owner, Instant now,
                List<AccountModerationRepository.HistoryEntry> history) {
            Suspension suspension = account.suspendedAt(now)
                    ? new Suspension(account.suspensionStart(), account.suspendedUntil(), account.suspensionReason())
                    : null;
            return new Member(account.id(), account.displayName(), account.email(), account.phoneE164(),
                    account.phoneVerified(), account.createdAt(), owner, suspension,
                    history.stream().map(Action::of).toList());
        }
    }

    /** @param until end of the suspension, {@code null} for a permanent one */
    public record Suspension(Instant since, Instant until, String reason) {
    }

    /**
     * @param actorId        the owner who decided, {@code null} for the end of a timed suspension
     * @param until          end of a suspension ({@code SUSPEND}), {@code null} for a permanent one
     * @param conversationId the reported conversation the decision was taken from
     */
    public record Action(ModerationAction action, Instant at, UUID actorId, String reason, Instant until,
            UUID conversationId) {

        static Action of(AccountModerationRepository.HistoryEntry entry) {
            return new Action(entry.action(), entry.at(), entry.actorId(), entry.reason(), entry.until(),
                    entry.conversationId());
        }
    }
}
