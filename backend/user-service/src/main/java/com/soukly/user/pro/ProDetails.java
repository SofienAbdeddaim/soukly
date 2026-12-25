package com.soukly.user.pro;

/** Validated and normalized details of a pro profile, as typed in the pro form. Optional members are {@code null}. */
record ProDetails(String businessName, BusinessType businessType, String governorateCode, String delegationCode,
        String logoKey, String description, String openingHours, String websiteUrl, String facebookUrl,
        String registrationNumber) {

    @Override
    public String toString() {
        // Never the registration number
        return "ProDetails[businessName=" + businessName + ", businessType=" + businessType + "]";
    }
}
