package com.soukly.listing.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QueryInterpreterTest {

    @Test
    void wordsAreNormalizedSplitAndFreedOfStopWords() {
        assertThat(QueryInterpreter.words("Voiture à vendre, Peugeot-208!")).containsExactly("voiture", "peugeot",
                "208");
        // A single digit is kept, a single letter is not
        assertThat(QueryInterpreter.words("golf 7 s")).containsExactly("golf", "7");
        // Only stop words: they are searched
        assertThat(QueryInterpreter.words("de la")).containsExactly("de", "la");
        assertThat(QueryInterpreter.words("a b c d e f g h i j k l m n o p")).isEmpty();
        assertThat(QueryInterpreter.words("un deux trois quatre cinq six sept huit neuf")).hasSize(8);
    }

    @Test
    void typoBudgetGrowsWithTheLengthAndIsNoneForNumbers() {
        assertThat(QueryInterpreter.typoBudget("sac")).isZero();
        assertThat(QueryInterpreter.typoBudget("golf")).isEqualTo(1);
        assertThat(QueryInterpreter.typoBudget("ordinateur")).isEqualTo(2);
        assertThat(QueryInterpreter.typoBudget("2019")).isZero();
        assertThat(QueryInterpreter.typoBudget("ps5")).isZero();
    }

    @Test
    void variantsDropThePluralAndTheArabicArticle() {
        assertThat(QueryInterpreter.variants("voitures")).containsExactly("voiture");
        assertThat(QueryInterpreter.variants("velo")).isEmpty();
        assertThat(QueryInterpreter.variants("السياره")).contains("سياره", "سيار", "السيار");
        assertThat(QueryInterpreter.variants("سيارات")).contains("سيار", "السيارات");
    }

    @Test
    void operandsAreQuoted() {
        assertThat(QueryInterpreter.operand("l'auto", true)).isEqualTo("'l''auto':*");
        assertThat(QueryInterpreter.operand("a\\b", false)).isEqualTo("'a\\\\b'");
    }

    @Test
    void aWordNamesALabelWordByItselfItsBeginningOrWithATypingMistake() {
        assertThat(QueryInterpreter.names("voiture", "voitures", 3)).isTrue();
        assertThat(QueryInterpreter.names("tel", "telephones", 3)).isTrue();
        assertThat(QueryInterpreter.names("apartement", "appartements", 3)).isTrue();
        assertThat(QueryInterpreter.names("jerba", "djerba", 4)).isTrue();
        assertThat(QueryInterpreter.names("سياره", "سيارات", 3)).isTrue();
        assertThat(QueryInterpreter.names("bar", "barraket", 4)).isFalse();
        assertThat(QueryInterpreter.names("sac", "sacs", 4)).isTrue();
        assertThat(QueryInterpreter.names("lit", "livres", 3)).isFalse();
    }

    @Test
    void distanceIsLevenshtein() {
        assertThat(QueryInterpreter.distance("kitten", "sitting")).isEqualTo(3);
        assertThat(QueryInterpreter.distance("", "abc")).isEqualTo(3);
        assertThat(QueryInterpreter.distance("same", "same")).isZero();
    }
}
