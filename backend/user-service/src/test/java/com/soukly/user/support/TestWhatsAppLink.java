package com.soukly.user.support;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.soukly.user.phone.OtpProperties;
import com.soukly.user.phone.WhatsAppLinkSettings;
import com.soukly.user.phone.WhatsAppReplier;

/**
 * Verification by WhatsApp message in the tests (VER-01): on by default with a test number, app secret and verify
 * token, replies recorded instead of sent; a test may turn it off.
 */
public final class TestWhatsAppLink implements WhatsAppLinkSettings, WhatsAppReplier {

    public static final String NUMBER = "21650000000";
    public static final String APP_SECRET = "test-app-secret";
    public static final String VERIFY_TOKEN = "test-verify-token";

    private static final OtpProperties.WhatsAppLink ON = new OtpProperties.WhatsAppLink("+" + NUMBER, APP_SECRET,
            VERIFY_TOKEN, Duration.ofMinutes(30), 20, true);
    private static final OtpProperties.WhatsAppLink OFF = new OtpProperties.WhatsAppLink(null, null, null,
            Duration.ofMinutes(30), 20, false);

    public record Reply(String phone, String text) {
    }

    private final List<Reply> replies = new CopyOnWriteArrayList<>();
    private volatile boolean on = true;

    @Override
    public OtpProperties.WhatsAppLink current() {
        return on ? ON : OFF;
    }

    @Override
    public void reply(String phoneE164, String text) {
        replies.add(new Reply(phoneE164, text));
    }

    public void off() {
        on = false;
    }

    public List<Reply> replies() {
        return List.copyOf(replies);
    }

    public void reset() {
        on = true;
        replies.clear();
    }
}
