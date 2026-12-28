package com.soukly.user.moderation;

/** A decision about an account, in {@code account_moderation_actions} (ADM-02). */
public enum ModerationAction {
    /** Suspended by an owner, for a time or for good. */
    SUSPEND,
    /** Suspension lifted early by an owner. */
    LIFT,
    /** End date of a timed suspension passed (no actor). */
    REINSTATE,
    /** Warned by email after reported messages. */
    WARN
}
