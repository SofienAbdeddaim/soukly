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
        @DefaultValue WhatsAppLink whatsappLink,
        @DefaultValue Sms sms) {

    /**
     * WhatsApp Cloud API ({@code WHATSAPP_*}). The paid channel (a code sent with an authentication template) is off
     * while the token, the phone number id or the template is empty; the token and the phone number id alone are
     * enough for the free replies of the WhatsApp link ({@link WhatsAppLink#reply()}).
     *
     * @param accessToken   system user token of the Soukly business portfolio, with {@code whatsapp_business_messaging}
     * @param phoneNumberId id of the sending number in WhatsApp Manager (not the number itself)
     * @param templateName  authentication template with a copy-code button, approved in fr, ar and en; empty: the
     *                      paid template channel is off
     * @param graphVersion  Graph API version, the one social-publisher uses
     * @param baseUrl       origin of the Graph API (changed by the tests only)
     */
    public record WhatsApp(String accessToken, String phoneNumberId,
            String templateName,
            @DefaultValue("v26.0") String graphVersion,
            @DefaultValue("https://graph.facebook.com") URI baseUrl) {

        /** The Cloud API can send messages from the Soukly number. */
        boolean canSend() {
            return notBlank(accessToken) && notBlank(phoneNumberId);
        }

        /** The paid channel: codes sent with the authentication template. */
        boolean configured() {
            return canSend() && notBlank(templateName);
        }

        @Override
        public String toString() {
            return "WhatsApp[configured=" + configured() + ", template=" + templateName + "]";
        }
    }

    /**
     * Verification by a WhatsApp message from the member ({@code WHATSAPP_LINK_*}), free: the member opens a chat with
     * the Soukly number with a short code typed in, sends it, and the Cloud API webhook tells Soukly which number sent
     * it. Off while the number, the app secret or the verify token is empty.
     *
     * @param number      the Soukly WhatsApp number that members write to, E.164 or digits ({@code 21650123456})
     * @param appSecret   secret of the Meta app, which signs every webhook call ({@code X-Hub-Signature-256})
     * @param verifyToken the token typed in the webhook settings of the Meta app, checked when Meta subscribes
     * @param ttl         how long a code waits for its message
     * @param maxPerDay   codes per account in the last 24 hours
     * @param reply       answer the member in WhatsApp ("Your number is verified"); needs the token and phone number id
     *                    of {@link WhatsApp}. A reply inside the 24-hour customer service window is free within the
     *                    monthly free allowance of Meta
     */
    public record WhatsAppLink(String number, String appSecret, String verifyToken,
            @DefaultValue("30m") Duration ttl,
            @DefaultValue("20") int maxPerDay,
            @DefaultValue("false") boolean reply) {

        public boolean configured() {
            return notBlank(number) && notBlank(appSecret) && notBlank(verifyToken);
        }

        /** The number as {@code wa.me} wants it: digits only. */
        public String digits() {
            return number == null ? "" : number.replaceAll("\\D", "");
        }

        @Override
        public String toString() {
            return "WhatsAppLink[configured=" + configured() + ", reply=" + reply + "]";
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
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

        @Override
        public String toString() {
            return "Sms[configured=" + configured() + "]";
        }
    }
}
