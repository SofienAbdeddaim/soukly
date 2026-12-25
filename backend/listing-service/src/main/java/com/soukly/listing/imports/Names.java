package com.soukly.listing.imports;

import java.text.Normalizer;
import java.util.Locale;

/**
 * How the names typed in a spreadsheet are compared with the codes and labels of the referentials: case, accents,
 * Arabic diacritics, spaces, hyphens and apostrophes are ignored ("Sakiet Ezzit" = "sakiet-ezzit" = "SAKIET EZ-ZIT"
 * is not guaranteed, but "Ben Arous" = "ben-arous" is).
 */
final class Names {

    private Names() {
    }

    static String key(String text) {
        if (text == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(text.strip(), Normalizer.Form.NFD);
        return decomposed
                // Latin accents and Arabic harakat, tatweel
                .replaceAll("[\\p{M}\\u0640]", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\-_'’.]+", "");
    }
}
