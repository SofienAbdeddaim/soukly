package com.soukly.user.pro;

/** Bodies of the pro endpoints (PRO-01). */
final class ProRequests {

    private ProRequests() {
    }

    /**
     * {@code PUT /users/me/pro}: every member of the pro form; optional ones may be {@code null} or left out.
     *
     * @param slug       new address of the shop page, at most once per {@link ProProperties#slugChangeInterval()};
     *                   left out or unchanged: the address stays
     * @param inviteCode code of the invite link the account was created with, used once
     */
    record Save(String businessName, String businessType, String governorateCode, String delegationCode,
            String logoKey, String description, String openingHours, String websiteUrl, String facebookUrl,
            String registrationNumber, String slug, String inviteCode) {

        @Override
        public String toString() {
            return "Save[businessName=" + businessName + "]";
        }
    }

    /** {@code POST /users/admin/pros/{id}/refuse} and {@code withdraw}: the reason sent to the pro by email. */
    record Decision(String reason) {
    }
}
