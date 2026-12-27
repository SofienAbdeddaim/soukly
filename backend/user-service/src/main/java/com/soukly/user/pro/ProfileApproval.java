package com.soukly.user.pro;

/**
 * Review of a pro profile by the owners of Soukly: a new profile is {@code PENDING} and its shop stays hidden until
 * an owner moves it to {@code APPROVED}; a {@code DECLINED} profile goes back to {@code PENDING} when the pro saves it
 * again. Profiles made through an invite link of an owner are approved at once.
 */
public enum ProfileApproval {
    PENDING, APPROVED, DECLINED
}
