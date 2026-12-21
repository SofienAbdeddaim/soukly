package com.soukly.user.push;

import java.util.Map;

/**
 * What a device shows, in the language of the account, and what the app reads when it is tapped: {@code type} (a
 * {@link PushKind#code()}) and {@code path}, the page to open, such as {@code /fr/account/listings}. No personal data
 * beyond the title of the listing.
 */
public record PushMessage(String title, String body, Map<String, String> data) {
}
