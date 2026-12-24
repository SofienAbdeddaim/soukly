package com.soukly.user.owner;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Accounts that see the owner dashboard, bound from {@code soukly.user.owner.*}.
 *
 * @param emails sign-in addresses of the owners ({@code OWNER_EMAILS}, comma-separated); empty: nobody
 */
@ConfigurationProperties("soukly.user.owner")
public record OwnerProperties(@DefaultValue List<String> emails) {

    public OwnerProperties {
        emails = emails.stream()
                .filter(Objects::nonNull)
                .map(email -> email.trim().toLowerCase(Locale.ROOT))
                .filter(email -> !email.isEmpty())
                .toList();
    }
}
