package com.soukly.user.traffic;

/**
 * A visit ping, sent by the front end when a page opens and then every minute while it is visible. Every field is
 * optional: a ping without a valid {@code visitorId} is ignored, an unknown value counts as the default.
 *
 * @param visitorId random id kept by the browser or the app (UUID)
 * @param platform  {@code web} (default) or {@code app}
 * @param device    {@code mobile} (default) or {@code desktop}
 * @param source    where the visit came from: {@code facebook}, {@code instagram}, {@code google}, {@code other} or
 *                  {@code direct} (default)
 */
public record PingRequest(String visitorId, String platform, String device, String source) {
}
