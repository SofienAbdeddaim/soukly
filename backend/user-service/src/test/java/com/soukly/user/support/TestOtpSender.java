package com.soukly.user.support;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import com.soukly.user.account.Language;
import com.soukly.user.phone.OtpChannel;
import com.soukly.user.phone.OtpDeliveryException;
import com.soukly.user.phone.OtpSender;

/**
 * One-time code provider of the tests (VER-01): records the codes that would go to WhatsApp or by SMS, never calls a
 * provider. Both channels are on by default; a test may turn them off, or make the next send fail.
 */
public final class TestOtpSender implements OtpSender {

    public record Sent(OtpChannel channel, String phone, String code, Language language) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private volatile Set<OtpChannel> channels = EnumSet.allOf(OtpChannel.class);
    private volatile boolean failNext;

    @Override
    public Set<OtpChannel> channels() {
        return channels;
    }

    @Override
    public void send(OtpChannel channel, String phoneE164, String code, Language language) {
        if (failNext) {
            failNext = false;
            throw new OtpDeliveryException("refused by the test");
        }
        sent.add(new Sent(channel, phoneE164, code, language));
    }

    /** Only these channels are configured; none turns phone verification off. */
    public void onlyChannels(OtpChannel... configured) {
        channels = configured.length == 0 ? Collections.emptySet()
                : Collections.unmodifiableSet(EnumSet.of(configured[0], configured));
    }

    public void failNext() {
        failNext = true;
    }

    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    /** The last code sent. */
    public Sent last() {
        if (sent.isEmpty()) {
            throw new IllegalStateException("No code was sent");
        }
        return sent.getLast();
    }

    public void reset() {
        sent.clear();
        channels = EnumSet.allOf(OtpChannel.class);
        failNext = false;
    }
}
