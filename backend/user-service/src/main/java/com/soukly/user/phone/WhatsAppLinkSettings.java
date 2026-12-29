package com.soukly.user.phone;

/**
 * The settings of the verification by WhatsApp message in force ({@code soukly.user.otp.whatsapp-link}); a bean, so
 * that the tests can turn it off.
 */
public interface WhatsAppLinkSettings {

    OtpProperties.WhatsAppLink current();

    default boolean on() {
        return current().configured();
    }
}
