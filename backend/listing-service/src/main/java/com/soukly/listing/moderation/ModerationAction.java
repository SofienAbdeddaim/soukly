package com.soukly.listing.moderation;

/** A decision of an owner of Soukly on a listing (ADM-01), kept in {@code moderation_actions}. */
public enum ModerationAction {
    /** Removed: hidden, the open reports are closed as {@code ACTIONED}. */
    REMOVE,
    /** Kept: the open reports are closed as {@code DISMISSED}. */
    KEEP,
    /** Back online after a removal by mistake. */
    RESTORE
}
