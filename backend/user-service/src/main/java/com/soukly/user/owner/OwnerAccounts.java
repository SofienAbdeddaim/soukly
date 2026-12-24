package com.soukly.user.owner;

import java.util.Locale;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;

/**
 * Tells whether an account is one of the owners of Soukly, who see the dashboard of the site: an active account
 * whose sign-in address is listed in {@code OWNER_EMAILS}. The access token of an owner carries the {@code OWNER}
 * role, checked by every service on its {@code /admin/**} paths.
 */
@Component
@EnableConfigurationProperties(OwnerProperties.class)
public class OwnerAccounts {

    public static final String ROLE = "OWNER";

    private static final Logger log = LoggerFactory.getLogger(OwnerAccounts.class);

    private final Set<String> emails;

    OwnerAccounts(OwnerProperties properties) {
        this.emails = Set.copyOf(properties.emails());
        if (emails.isEmpty()) {
            log.info("OWNER_EMAILS is not set: nobody sees the owner dashboard");
        }
    }

    public boolean isOwner(UserAccount account) {
        return account.status() == AccountStatus.ACTIVE && account.email() != null
                && emails.contains(account.email().toLowerCase(Locale.ROOT));
    }
}
