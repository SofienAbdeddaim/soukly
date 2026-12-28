package com.soukly.user.pro;

import org.springframework.stereotype.Component;

import com.soukly.user.account.UserAccount;
import com.soukly.user.phone.OtpSender;

/**
 * Whether the phone number of an account is verified, for the "Verified pro" badge (PRO-01, VER-01). The badge asks
 * for it only when {@code soukly.user.pro.require-verified-phone} is on and a channel can send codes in this
 * environment: without WhatsApp nor SMS, nobody could get the badge.
 */
@Component
class PhoneVerification {

    private final ProProperties properties;
    private final OtpSender sender;

    PhoneVerification(ProProperties properties, OtpSender sender) {
        this.properties = properties;
        this.sender = sender;
    }

    boolean required() {
        return properties.requireVerifiedPhone() && sender.enabled();
    }

    boolean isVerified(UserAccount account) {
        return account.phoneVerified();
    }
}
