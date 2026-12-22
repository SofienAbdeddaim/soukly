package com.soukly.user.push;

/** Without the credentials of the Firebase project, push notifications are turned off: nothing is sent. */
final class DisabledPushSender implements PushSender {

    @Override
    public boolean enabled() {
        return false;
    }

    @Override
    public Result send(String token, PushMessage message) {
        return Result.FAILED;
    }
}
