package com.soukly.user.push;

import java.util.UUID;

/** A device of the mobile app that receives the push notifications of an account (MOB-06). */
public record PushDevice(UUID id, String token, PushPlatform platform) {
}
