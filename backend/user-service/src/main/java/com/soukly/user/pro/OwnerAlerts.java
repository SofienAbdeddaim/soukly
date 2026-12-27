package com.soukly.user.pro;

import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.mail.AccountMail;
import com.soukly.user.owner.OwnerProperties;

/**
 * Emails every owner of Soukly ({@code OWNER_EMAILS} with an active account) when a pro asks for a review: a new or
 * corrected pro profile, or the "Verified pro" badge. Sent after the transaction commits, in each owner's language.
 */
@Component
class OwnerAlerts {

    static final String PROFILE = "profile";
    static final String BADGE = "badge";

    private final List<String> emails;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher mails;

    OwnerAlerts(OwnerProperties owners, UserAccountRepository users, ApplicationEventPublisher mails) {
        this.emails = owners.emails();
        this.users = users;
        this.mails = mails;
    }

    void requested(String kind, ProProfile pro) {
        for (String email : emails) {
            users.findByEmail(email).filter(owner -> owner.status() == AccountStatus.ACTIVE)
                    .ifPresent(owner -> mails.publishEvent(new AccountMail.ProRequestReceived(owner.id(),
                            owner.email(), owner.displayName(), owner.preferredLanguage(), kind,
                            pro.businessName())));
        }
    }
}
