package com.soukly.listing.search;

import java.util.List;
import java.util.Set;

/**
 * One word of the query and everything it may match: a listing matches the word when its title, brand, model or
 * description holds one of the {@code terms}, or when it belongs to one of the categories or places the word names.
 *
 * @param text          the word, normalized ({@link SearchText#normalize})
 * @param exactTerms    the word as typed, as {@code tsquery} operands (a prefix from three characters)
 * @param terms         {@code exactTerms} plus its spelling variants and the corrections of a typing mistake
 * @param categoryCodes subcategories whose label (or whose family's label) the word names
 * @param governorates  governorates whose name the word names
 * @param delegations   delegations whose name the word names
 */
record SearchWord(String text, List<String> exactTerms, List<String> terms, Set<String> categoryCodes,
        Set<String> governorates, Set<String> delegations) {

    /** The {@code tsquery} of the word: any of its terms. */
    String tsquery() {
        return String.join(" | ", terms);
    }
}
