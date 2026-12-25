package com.soukly.user.pro;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Object keys of the pro logos. listing-service re-encodes the uploaded image (512 px square WebP, PRO-01) and writes
 * it under {@code listings/pro-logos/{userId}/{logoId}.webp}, the publicly readable prefix of the photo bucket; a
 * profile only accepts a key of its own account.
 */
final class LogoKeys {

    private static final Pattern KEY = Pattern.compile(
            "^listings/pro-logos/([0-9a-f-]{36})/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.webp$");

    private LogoKeys() {
    }

    static boolean belongsTo(String key, UUID userId) {
        var matcher = KEY.matcher(key);
        return matcher.matches() && matcher.group(1).equals(userId.toString());
    }
}
