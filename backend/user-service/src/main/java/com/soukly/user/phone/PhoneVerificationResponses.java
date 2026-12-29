package com.soukly.user.phone;

import java.time.Instant;
import java.util.List;

/** Answers of the phone verification endpoints (VER-01). The code is never part of them. */
public final class PhoneVerificationResponses {

    private PhoneVerificationResponses() {
    }

    /**
     * @param available  phone verification is offered in this environment
     * @param channels   channels that can send a code, WhatsApp first
     * @param phone      current number of the account, E.164
     * @param verified   the current number is verified
     * @param verifiedAt when it was, {@code null} when it is not
     * @param pending    the code waiting to be typed, {@code null} when none
     * @param whatsappNumber the Soukly WhatsApp number to write to (digits, as {@code wa.me} wants them) when the
     *                       verification by WhatsApp message is on, {@code null} when it is off
     * @param link       the code waiting to be sent by WhatsApp message, {@code null} when none
     */
    public record Status(boolean available, List<OtpChannel> channels, String phone, boolean verified,
            Instant verifiedAt, Pending pending, String whatsappNumber, Link link) {
    }

    /**
     * A code to send to the Soukly WhatsApp number from the member's own WhatsApp.
     *
     * @param phone     masked number that has to send it, {@code +216 •• ••• 456}
     * @param newNumber that number is not the current one (a change of number)
     * @param code      the code, {@code SK-7KQ2M9}: not a secret, only that number can use it
     */
    public record Link(String phone, boolean newNumber, String code, Instant expiresAt) {
    }

    /**
     * @param phone     masked number the code went to, {@code +216 •• ••• 456}
     * @param newNumber the code went to another number than the current one (a change of number)
     * @param resendAt  when another code may be asked for
     */
    public record Pending(String phone, boolean newNumber, OtpChannel channel, Instant expiresAt, Instant resendAt) {
    }
}
