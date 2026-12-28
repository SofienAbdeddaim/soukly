package com.soukly.user.mail;

import java.time.Instant;
import java.util.UUID;

import com.soukly.user.account.Language;
import com.soukly.user.contact.ContactTopic;

/**
 * Email to send once the transaction that requested it commits. Published as an application event.
 */
public sealed interface AccountMail {

    UUID userId();

    String to();

    String displayName();

    Language language();

    /** Link to verify the email of a pending account; {@code token} is never stored or logged. */
    record Verification(UUID userId, String to, String displayName, Language language, String token)
            implements AccountMail {

        @Override
        public String toString() {
            return "Verification[userId=" + userId + "]";
        }
    }

    /** Someone tried to register with the email of an active account. */
    record AccountExists(UUID userId, String to, String displayName, Language language) implements AccountMail {

        @Override
        public String toString() {
            return "AccountExists[userId=" + userId + "]";
        }
    }

    /** Link to choose a new password (AUTH-04); {@code token} is never stored or logged. */
    record PasswordReset(UUID userId, String to, String displayName, Language language, String token)
            implements AccountMail {

        @Override
        public String toString() {
            return "PasswordReset[userId=" + userId + "]";
        }
    }

    /** The password was reset at {@code changedAt}; tells the owner what to do if it was not them. */
    record PasswordChanged(UUID userId, String to, String displayName, Language language, Instant changedAt)
            implements AccountMail {

        @Override
        public String toString() {
            return "PasswordChanged[userId=" + userId + "]";
        }
    }

    /** Link to confirm a new address (AUTH-05), sent to that address; {@code token} is never stored or logged. */
    record EmailChangeConfirmation(UUID userId, String to, String displayName, Language language, String token)
            implements AccountMail {

        @Override
        public String toString() {
            return "EmailChangeConfirmation[userId=" + userId + "]";
        }
    }

    /** Tells the current address that a change to {@code newEmail} was asked. */
    record EmailChangeRequested(UUID userId, String to, String displayName, Language language, String newEmail)
            implements AccountMail {

        @Override
        public String toString() {
            return "EmailChangeRequested[userId=" + userId + "]";
        }
    }

    /** The account was deleted (AUTH-05); sent to the address it had. */
    record AccountDeleted(UUID userId, String to, String displayName, Language language) implements AccountMail {

        @Override
        public String toString() {
            return "AccountDeleted[userId=" + userId + "]";
        }
    }
    /** The owners approved the "Verified pro" badge (PRO-01); {@code slug} gives the link of the shop page. */
    record ProBadgeApproved(UUID userId, String to, String displayName, Language language, String businessName,
            String slug) implements AccountMail {

        @Override
        public String toString() {
            return "ProBadgeApproved[userId=" + userId + "]";
        }
    }

    /** The owners refused the badge, with {@code reason}; the pro may ask again once it is fixed. */
    record ProBadgeRefused(UUID userId, String to, String displayName, Language language, String businessName,
            String reason) implements AccountMail {

        @Override
        public String toString() {
            return "ProBadgeRefused[userId=" + userId + "]";
        }
    }

    /** The owners withdrew a badge they had approved, with {@code reason}. */
    record ProBadgeWithdrawn(UUID userId, String to, String displayName, Language language, String businessName,
            String reason) implements AccountMail {

        @Override
        public String toString() {
            return "ProBadgeWithdrawn[userId=" + userId + "]";
        }
    }

    /** The owners approved a new pro profile: the shop page at {@code slug} is open. */
    record ProProfileApproved(UUID userId, String to, String displayName, Language language, String businessName,
            String slug) implements AccountMail {

        @Override
        public String toString() {
            return "ProProfileApproved[userId=" + userId + "]";
        }
    }

    /** The owners declined a pro profile, with {@code reason}; the pro may fix it and send it again. */
    record ProProfileDeclined(UUID userId, String to, String displayName, Language language, String businessName,
            String reason) implements AccountMail {

        @Override
        public String toString() {
            return "ProProfileDeclined[userId=" + userId + "]";
        }
    }

    /**
     * To an owner of Soukly ({@code userId} is the owner's account): a pro asked for a review, {@code kind}
     * {@code profile} (a new or corrected pro profile) or {@code badge} (the "Verified pro" badge).
     */
    record ProRequestReceived(UUID userId, String to, String displayName, Language language, String kind,
            String businessName) implements AccountMail {

        @Override
        public String toString() {
            return "ProRequestReceived[userId=" + userId + ", kind=" + kind + "]";
        }
    }

    /**
     * The owners suspended the account (ADM-02) until {@code until}, or for good when it is {@code null}. Never says
     * who reported nor the reason written by the owner: the member answers this email to ask.
     */
    record AccountSuspended(UUID userId, String to, String displayName, Language language, Instant until)
            implements AccountMail {

        @Override
        public String toString() {
            return "AccountSuspended[userId=" + userId + "]";
        }
    }

    /** Messages of the member were reported and read by the owners, who warn them (ADM-02). */
    record MessagesReported(UUID userId, String to, String displayName, Language language) implements AccountMail {

        @Override
        public String toString() {
            return "MessagesReported[userId=" + userId + "]";
        }
    }

    /**
     * A visitor wrote through the contact form: sent to one owner ({@code userId} is {@code null} when no account has
     * this owner address), with the visitor's address as Reply-To. The message is never logged.
     *
     * @param pageLanguage language of the page the visitor wrote from
     */
    record ContactMessage(UUID userId, String to, String displayName, Language language, String senderName,
            String senderEmail, ContactTopic topic, Language pageLanguage, String message, Instant sentAt)
            implements AccountMail {

        @Override
        public String toString() {
            return "ContactMessage[topic=" + topic + "]";
        }
    }
}
