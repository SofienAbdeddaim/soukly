package com.soukly.user.phone;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Phone verification by one-time code (VER-01), bound from {@code soukly.user.otp.*}. Provider keys come from the VM
 * {@code .env} only, never from the repository.
 *
 * @param codeTtl        how long a code works
 * @param maxAttempts    wrong codes before the code no longer works
 * @param resendAfter    wait before another code may be asked for
 * @param maxPerHour     codes per number (and per account) in the last hour
 * @param maxPerDay      codes per number (and per account) in the last 24 hours
 * @param connectTimeout connection to a provider
 * @param readTimeout    answer of a provider
 */
@ConfigurationProperties("soukly.user.otp")
public record OtpProperties(
        @DefaultValue("10m") Duration codeTtl,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("60s") Duration resendAfter,
        @DefaultValue("3") int maxPerHour,
        @DefaultValue("10") int maxPerDay,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("10s") Duration readTimeout,
        @DefaultValue WhatsApp whatsapp,
        @DefaultValue Sms sms) {

    /**
     * WhatsApp Cloud API ({@code WHATSAPP_*}); off while the token or the phone number id is empty.
     *
     * @param accessToken   system user token of the Soukly business portfolio, with {@code whatsapp_business_messaging}
     * @param phoneNumberId id of the sending number in WhatsApp Manager (not the number itself)
     * @param templateName  authentication template with a copy-code button, approved in fr, ar and en
     * @param graphVersion  Graph API version, the one social-publisher uses
     * @param baseUrl       origin of the Graph API (changed by the tests only)
     */
    public record WhatsApp(String accessToken, String phoneNumberId,
            @DefaultValue("soukly_code") String templateName,
            @DefaultValue("v26.0") String graphVersion,
            @DefaultValue("https://graph.facebook.com") URI baseUrl) {

        boolean configured() {
            return accessToken != null && !accessToken.isBlank() && phoneNumberId != null
                    && !phoneNumberId.isBlank();
        }

        @Override
        public String toString() {
            return "WhatsApp[configured=" + configured() + ", template=" + templateName + "]";
        }
    }

    /**
     * SMS through Twilio's Messages API ({@code SMS_*}); off while the account, the token or the sender is empty.
     *
     * @param accountSid account of Twilio ({@code AC…})
     * @param authToken  its auth token (or the secret of an API key, with {@code apiKeySid})
     * @param apiKeySid  optional API key ({@code SK…}) used instead of the account for the basic authentication
     * @param from       sender: an alphanumeric id ({@code Soukly}), a number, or a Messaging Service ({@code MG…})
     * @param baseUrl    origin of the API (changed by the tests only)
     */
    public record Sms(String accountSid, String authToken, String apiKeySid, String from,
            @DefaultValue("https://api.twilio.com") URI baseUrl) {

        boolean configured() {
            return notBlank(accountSid) && notBlank(authToken) && notBlank(from);
        }

        private static boolean notBlank(String value) {
            return value != null && !value.isBlank();
        }

        @Override
        public String toString() {
            return "Sms[configured=" + configured() + "]";
        }
    }
}
