package com.soukly.user.session;

/**
 * Body of {@code refresh} and {@code logout} for the mobile app (MOB-03): the refresh token kept in the device secure
 * storage. Never logged.
 */
record NativeTokenRequest(String refreshToken) {

    @Override
    public String toString() {
        return "NativeTokenRequest[redacted]";
    }
}
