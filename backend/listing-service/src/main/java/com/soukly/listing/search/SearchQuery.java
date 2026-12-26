package com.soukly.listing.search;

import java.util.List;
import java.util.stream.Collectors;

/**
 * The text of a search, read word by word ({@link QueryInterpreter}).
 *
 * @param text  {@code q} as given (trimmed), for the similarity of the whole title in the relevance score
 * @param words the words that must match; empty when the query holds no letter nor digit (nothing matches)
 */
record SearchQuery(String text, List<SearchWord> words) {

    /** Every term of every word: the more words a listing holds, the higher its relevance. */
    String rankTsquery() {
        return tsquery(words.stream().flatMap(word -> word.terms().stream()).toList());
    }

    /** The words as typed: a listing that holds them without a correction comes first. */
    String exactTsquery() {
        return tsquery(words.stream().flatMap(word -> word.exactTerms().stream()).toList());
    }

    private static String tsquery(List<String> terms) {
        // An empty tsquery matches nothing and ranks 0
        return terms.stream().distinct().collect(Collectors.joining(" | "));
    }
}
