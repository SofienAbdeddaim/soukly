package com.soukly.common.event;

import java.time.Instant;

/**
 * Data of {@code user.suspended} (ADM-02). Never the reason, who reported or who decided.
 *
 * @param until end of the suspension, {@code null} for a permanent one; {@code user.reinstated} follows when it ends
 */
public record UserSuspendedData(Instant until) {
}
