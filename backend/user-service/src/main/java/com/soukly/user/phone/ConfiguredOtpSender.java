package com.soukly.user.phone;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import com.soukly.user.account.Language;

/** The channels configured for this environment: WhatsApp, SMS, both, or none (phone verification off). */
class ConfiguredOtpSender implements OtpSender {

    private final WhatsAppOtpSender whatsApp;
    private final TwilioSmsSender sms;
    private final Set<OtpChannel> channels;

    ConfiguredOtpSender(WhatsAppOtpSender whatsApp, TwilioSmsSender sms) {
        this.whatsApp = whatsApp;
        this.sms = sms;
        EnumSet<OtpChannel> configured = EnumSet.noneOf(OtpChannel.class);
        if (whatsApp != null) {
            configured.add(OtpChannel.WHATSAPP);
        }
        if (sms != null) {
            configured.add(OtpChannel.SMS);
        }
        this.channels = Collections.unmodifiableSet(configured);
    }

    @Override
    public Set<OtpChannel> channels() {
        return channels;
    }

    @Override
    public void send(OtpChannel channel, String phoneE164, String code, Language language) {
        switch (channel) {
            case WHATSAPP -> {
                if (whatsApp == null) {
                    throw new IllegalStateException("WhatsApp is not configured");
                }
                whatsApp.send(phoneE164, code, language);
            }
            case SMS -> {
                if (sms == null) {
                    throw new IllegalStateException("SMS is not configured");
                }
                sms.send(phoneE164, code, language);
            }
        }
    }
}
