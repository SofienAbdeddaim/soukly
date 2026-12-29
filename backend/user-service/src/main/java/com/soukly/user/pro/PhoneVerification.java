package com.soukly.user.pro;

import org.springframework.stereotype.Component;

import com.soukly.user.account.UserAccount;
import com.soukly.user.phone.PhoneVerificationService;

/**
 * Whether the phone number of an account is verified, for the "Verified pro" badge (PRO-01, VER-01). The badge asks
 * for it only when {@code soukly.user.pro.require-verified-phone} is on and a channel can send codes in this
 * environment (the WhatsApp link, a WhatsApp code or SMS): without any, nobody could get the badge.
 */
@Component
class PhoneVerification {

    private final ProProperties properties;
    private final PhoneVerificationService verifications;

    PhoneVerification(ProProperties properties, PhoneVerificationService verifications) {
        this.properties = properties;
        this.verifications = verifications;
    }

    boolean required() {
        return properties.requireVerifiedPhone() && verifications.available();
    }

    boolean isVerified(UserAccount account) {
        return account.phoneVerified();
    }
}
