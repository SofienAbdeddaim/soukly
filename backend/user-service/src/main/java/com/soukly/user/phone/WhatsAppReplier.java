package com.soukly.user.phone;

/**
 * Answers a member who wrote to the Soukly WhatsApp number to verify their number (WhatsApp link). Best effort: a
 * reply that fails is logged and the verification stands. Implementations never log the text nor the whole number.
 */
public interface WhatsAppReplier {

    /** A replier that sends nothing, when replies are off. */
    WhatsAppReplier NONE = (phoneE164, text) -> {
    };

    /**
     * @param phoneE164 {@code +21620123456}, the number that just wrote to Soukly
     * @param text      plain text, sent inside the customer service window opened by the member's message
     */
    void reply(String phoneE164, String text);
}
