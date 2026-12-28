package com.soukly.listing.listing;

/** Why a member reports a listing, and why an owner of Soukly removes it (ADM-01). */
public enum ModerationReason {
    /** Fraud, payment asked in advance. */
    SCAM,
    /** Illegal or forbidden item. */
    FORBIDDEN,
    WRONG_CATEGORY,
    DUPLICATE,
    /** No longer available. */
    SOLD,
    OTHER
}
