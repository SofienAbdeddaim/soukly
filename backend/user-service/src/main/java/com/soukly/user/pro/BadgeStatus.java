package com.soukly.user.pro;

/**
 * State of the "Verified pro" badge (PRO-01). {@code NONE} until the pro asks for it; the owners of Soukly move a
 * {@code REQUESTED} badge to {@code VERIFIED} or {@code REFUSED}, and may withdraw a verified one (back to
 * {@code NONE}).
 */
public enum BadgeStatus {
    NONE, REQUESTED, VERIFIED, REFUSED
}
