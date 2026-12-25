package com.soukly.user.pro;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Locale;

/**
 * Addresses of the shop pages ({@code /{lang}/pro/{slug}}): lower-case Latin letters and digits separated by single
 * hyphens. Accents are removed ("Électro Gabès" → {@code electro-gabes}); a name with no Latin letter (Arabic only)
 * gets {@code pro-} and six random characters.
 */
final class Slugs {

    static final int MIN_LENGTH = 3;
    static final int MAX_LENGTH = 50;
    static final String PATTERN = "^[a-z0-9]+(-[a-z0-9]+)*$";

    private static final String RANDOM_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Slugs() {
    }

    /** The slug of a business name, never empty. */
    static String of(String businessName) {
        String ascii = Normalizer.normalize(businessName, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        String slug = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > MAX_LENGTH) {
            slug = slug.substring(0, MAX_LENGTH).replaceAll("-+$", "");
        }
        return slug.length() < MIN_LENGTH ? "pro-" + random(6) : slug;
    }

    /** Whether a slug typed by the pro is acceptable as it is. */
    static boolean isValid(String slug) {
        return slug != null && slug.length() >= MIN_LENGTH && slug.length() <= MAX_LENGTH && slug.matches(PATTERN);
    }

    /** {@code base} followed by {@code -2}, {@code -3}... */
    static String numbered(String base, int number) {
        String suffix = "-" + number;
        String head = base.length() + suffix.length() > MAX_LENGTH + 10
                ? base.substring(0, MAX_LENGTH + 10 - suffix.length()) : base;
        return head + suffix;
    }

    private static String random(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(RANDOM_ALPHABET.charAt(RANDOM.nextInt(RANDOM_ALPHABET.length())));
        }
        return builder.toString();
    }
}
