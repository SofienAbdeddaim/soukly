package com.soukly.user.phone;

import java.util.Set;

import com.soukly.user.account.Language;

/**
 * Sends a one-time code (VER-01). Adapters: {@link WhatsAppOtpSender} and {@link TwilioSmsSender}, chosen by the
 * configuration of each environment; none configured turns phone verification off ({@link #channels()} empty).
 * Implementations never log the code nor the whole number.
 */
public interface OtpSender {

    /** Channels that can send now, in the order they are offered: WhatsApp first. */
    Set<OtpChannel> channels();

    default boolean enabled() {
        return !channels().isEmpty();
    }

    /**
     * @param phoneE164 {@code +21620123456}
     * @throws OtpDeliveryException the provider refused the message or did not answer
     */
    void send(OtpChannel channel, String phoneE164, String code, Language language);
}
