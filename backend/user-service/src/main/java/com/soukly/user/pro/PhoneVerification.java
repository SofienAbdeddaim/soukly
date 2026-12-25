package com.soukly.user.pro;

import org.springframework.stereotype.Component;

import com.soukly.user.account.UserAccount;

/**
 * Whether the phone number of an account is verified, for the "Verified pro" badge (PRO-01).
 *
 * <p><b>Hook for VER-01.</b> Phone verification by one-time code does not exist yet: this answers {@code false} and
 * the badge does not require it ({@code soukly.user.pro.require-verified-phone=false}, the owner calls the pro instead).
 * VER-01 replaces the body with its own check (a verified-at date on the account) and turns the setting on: nothing
 * else changes, {@link ProService#requestBadge} and the answer of {@code GET /users/me/pro} already read both.
 */
@Component
class PhoneVerification {

    boolean isVerified(UserAccount account) {
        return false;
    }
}
