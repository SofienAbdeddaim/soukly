package com.soukly.user.pro;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the pro profiles (PRO-01), bound from {@code soukly.user.pro.*}.
 *
 * @param logoBaseUrl          public URL of the photo bucket ({@code PHOTO_PUBLIC_BASE_URL}), the logo key is appended
 * @param slugChangeInterval   a pro may change the address of their shop page once per this period
 * @param inviteTtl            validity of an invite link of the owners
 * @param requireVerifiedPhone the badge needs a verified phone number (VER-01), as soon as a way of verifying is
 *                             configured; off (the default, verification is optional): the owner checks the
 *                             number by calling the pro
 */
@ConfigurationProperties("soukly.user.pro")
public record ProProperties(URI logoBaseUrl,
        @DefaultValue("30d") Duration slugChangeInterval,
        @DefaultValue("30d") Duration inviteTtl,
        @DefaultValue("false") boolean requireVerifiedPhone) {

    /** Public URL of a logo key, {@code null} without logo. */
    public String logoUrl(String key) {
        if (key == null) {
            return null;
        }
        String base = logoBaseUrl.toString().replaceAll("/+$", "");
        return base + "/" + key;
    }
}
