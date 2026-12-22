package com.soukly.user.push;

/** Sends a push notification to one device (MOB-06); never throws. */
public interface PushSender {

    enum Result {
        /** Accepted by the provider. */
        SENT,
        /** The provider no longer knows the token: the device is forgotten. */
        TOKEN_INVALID,
        /** Not sent this time (provider unavailable, quota...); the token is kept. */
        FAILED
    }

    /** False when push is turned off (no credentials): nothing is sent. */
    boolean enabled();

    Result send(String token, PushMessage message);
}
