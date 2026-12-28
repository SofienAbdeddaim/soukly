package com.soukly.user.pro;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

/** Answers of the pro endpoints (PRO-01). Only {@link Own} and {@link Admin} carry the registration number. */
final class ProResponses {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private ProResponses() {
    }

    /**
     * {@code GET /users/me/pro}: the pro form and the state of the badge.
     *
     * @param slugChangeAllowedFrom when the address of the shop page may change again, {@code null}: now
     * @param checks                what the badge request needs, and whether it is met
     */
    record Own(String slug, String businessName, BusinessType businessType, String governorateCode,
            String delegationCode, String logoKey, String logoUrl, String description, String openingHours,
            String websiteUrl, String facebookUrl, String registrationNumber, BadgeStatus badgeStatus,
            Instant badgeRequestedAt, String refuseReason, Instant slugChangeAllowedFrom, BadgeChecks checks,
            ProfileApproval approval, Instant approvalRequestedAt, String declineReason) {

        @Override
        public String toString() {
            return "Own[slug=" + slug + "]";
        }
    }

    /**
     * @param phoneVerified      {@code null} while the badge does not need a verified phone (no channel for codes, VER-01)
     * @param publishedListing   {@code null} when listing-service did not answer
     */
    record BadgeChecks(boolean registrationNumber, Boolean publishedListing, Boolean phoneVerified) {
    }

    /**
     * {@code GET /users/pros/{slug}}: the public shop page. Never the registration number, the email or the phone.
     *
     * @param memberSince   month of the registration of the account, {@code 2026-03}
     * @param phoneVerified the number of the account is verified by a one-time code (VER-01)
     */
    record Public(String slug, String businessName, BusinessType businessType, String governorateCode,
            String delegationCode, String logoUrl, String description, String openingHours, String websiteUrl,
            String facebookUrl, boolean verified, String memberSince, boolean phoneVerified) {

        static Public of(ProProfile pro, Instant accountCreatedAt, boolean phoneVerified, ProProperties properties) {
            return new Public(pro.slug(), pro.businessName(), pro.businessType(), pro.governorateCode(),
                    pro.delegationCode(), properties.logoUrl(pro.logoKey()), pro.description(), pro.openingHours(),
                    pro.websiteUrl(), pro.facebookUrl(), pro.verified(), ProResponses.memberSince(accountCreatedAt),
                    phoneVerified);
        }
    }

    /** A pro in the "Pros" tab of the owners, with what they need to check the business and call it. */
    record Admin(UUID userId, String displayName, String email, String phone, boolean phoneVerified,
            String memberSince, String slug,
            String businessName, BusinessType businessType, String governorateCode, String delegationCode,
            String logoUrl, String websiteUrl, String facebookUrl, String registrationNumber, BadgeStatus badgeStatus,
            Instant badgeRequestedAt, Instant decidedAt, String refuseReason, Instant createdAt,
            ProfileApproval approval, Instant approvalRequestedAt, Instant approvalDecidedAt, String declineReason) {

        @Override
        public String toString() {
            return "Admin[userId=" + userId + "]";
        }
    }

    /** {@code GET /users/admin/pros}. */
    record AdminList(java.util.List<Admin> items) {
    }

    /**
     * {@code POST /users/admin/pro-invites}: the link, shown once.
     *
     * @param path path of the link after the language, {@code account/pro/join?code=…}
     */
    record Invite(String code, String path, Instant expiresAt) {

        @Override
        public String toString() {
            return "Invite[expiresAt=" + expiresAt + "]";
        }
    }

    /** {@code GET /users/pro-invites/{code}}: the link is still valid. */
    record InviteCheck(Instant expiresAt) {
    }

    static String memberSince(Instant createdAt) {
        return YearMonth.from(createdAt.atZone(TUNIS)).toString();
    }
}
