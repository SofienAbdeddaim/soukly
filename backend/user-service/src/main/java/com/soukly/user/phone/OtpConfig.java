package com.soukly.user.phone;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * Phone verification (VER-01): a WhatsApp message from the member when {@code WHATSAPP_LINK_NUMBER},
 * {@code WHATSAPP_APP_SECRET} and {@code WHATSAPP_WEBHOOK_VERIFY_TOKEN} are set (free, offered first); a code sent by
 * WhatsApp template when {@code WHATSAPP_ACCESS_TOKEN} and {@code WHATSAPP_PHONE_NUMBER_ID} and {@code WHATSAPP_OTP_TEMPLATE} are
 * set, SMS when {@code SMS_ACCOUNT_SID}, {@code SMS_AUTH_TOKEN} and {@code SMS_FROM} are set; with neither, the
 * feature is hidden and the Verified pro badge does not ask for it.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OtpProperties.class)
class OtpConfig {

    private static final Logger log = LoggerFactory.getLogger(OtpConfig.class);

    @Bean
    OtpSender otpSender(OtpProperties properties, @Qualifier("otpMessages") MessageSource otpMessages) {
        WhatsAppOtpSender whatsApp = properties.whatsapp().configured() ? new WhatsAppOtpSender(properties) : null;
        TwilioSmsSender sms = properties.sms().configured() ? new TwilioSmsSender(properties, otpMessages) : null;
        ConfiguredOtpSender sender = new ConfiguredOtpSender(whatsApp, sms);
        if (properties.whatsappLink().configured()) {
            log.info("Phone verification by WhatsApp message to the Soukly number is on");
        }
        if (sender.enabled()) {
            log.info("Phone verification by one-time code through {}", sender.channels());
        } else if (!properties.whatsappLink().configured()) {
            log.info("Phone verification is turned off: neither WHATSAPP_LINK_*, WHATSAPP_* nor SMS_* is set");
        }
        return sender;
    }

    @Bean
    WhatsAppLinkSettings whatsAppLinkSettings(OtpProperties properties) {
        return properties::whatsappLink;
    }

    /** Replies to the members who verify by WhatsApp message, when {@code WHATSAPP_LINK_REPLY} is on. */
    @Bean
    WhatsAppReplier whatsAppReplier(OtpProperties properties) {
        if (properties.whatsappLink().reply() && properties.whatsapp().canSend()) {
            return new CloudWhatsAppReplier(properties);
        }
        if (properties.whatsappLink().reply()) {
            log.warn("WHATSAPP_LINK_REPLY is on, but WHATSAPP_ACCESS_TOKEN or WHATSAPP_PHONE_NUMBER_ID is empty: no reply");
        }
        return WhatsAppReplier.NONE;
    }

    /** Texts of the SMS, {@code otp/messages_{fr,ar,en}.properties}. */
    @Bean
    ResourceBundleMessageSource otpMessages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("otp/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        messages.setAlwaysUseMessageFormat(true);
        return messages;
    }
}
