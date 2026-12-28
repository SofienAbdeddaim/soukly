package com.soukly.user.phone;

/** Numbers as the logs and the screens may show them: {@code +216 •• ••• 456}, never whole (VER-01). */
public final class PhoneMask {

    private PhoneMask() {
    }

    public static String mask(String phoneE164) {
        if (phoneE164 == null || phoneE164.length() < 7) {
            return "•••";
        }
        return phoneE164.substring(0, 4) + " •• ••• " + phoneE164.substring(phoneE164.length() - 3);
    }
}
