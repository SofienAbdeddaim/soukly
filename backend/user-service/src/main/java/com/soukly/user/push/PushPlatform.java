package com.soukly.user.push;

import java.util.Locale;

/** Operating system of a device of the mobile app (MOB-06), column {@code push_devices.platform}. */
public enum PushPlatform {
    ANDROID, IOS;

    /** {@code android} or {@code ios}, in any case; {@code null} for anything else. */
    static PushPlatform of(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.trim().toUpperCase(Locale.ROOT)) {
            case "ANDROID" -> ANDROID;
            case "IOS" -> IOS;
            default -> null;
        };
    }
}
