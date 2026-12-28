package com.soukly.user.phone;

/** How a one-time code reaches the member (VER-01). */
public enum OtpChannel {

    /** Authentication template of the WhatsApp Business Platform (Cloud API), tried first. */
    WHATSAPP,

    /** Text message through the SMS provider, the fallback. */
    SMS
}
