package com.soukly.listing.search;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import com.soukly.listing.referential.CategoryFamily;
import com.soukly.listing.referential.Delegation;
import com.soukly.listing.referential.Governorate;
import com.soukly.listing.referential.Labels;
import com.soukly.listing.referential.ReferentialService;
import com.soukly.listing.referential.Subcategory;

/**
 * Reads a query the way the shoppers type it: each word is searched on its own (in any order, as a prefix while it is
 * being typed, with a typing mistake, in the singular or the plural, with or without the Arabic article) and may also
 * name a category ("voiture", "شقة") or a place ("sousse", "hammamet") in French, Arabic or English.
 */
@Component
class QueryInterpreter {

    /** Words beyond this number are ignored: a query is a few keywords, not a sentence. */
    static final int MAX_WORDS = 8;
    /** Corrections kept for one word, the most frequent first. */
    static final int MAX_CORRECTIONS = 10;

    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern DIGIT = Pattern.compile("\\p{N}");
    private static final Pattern ARABIC = Pattern.compile("\\p{IsArabic}");
    /** The article and the prepositions glued to it: ال, وال, بال, فال, كال, لل */
    private static final Pattern ARABIC_ARTICLE = Pattern.compile("^(?:[وبفك]?ال|لل)");
    /** Feminine (ة, normalized to ه) and sound feminine plural (ات) */
    private static final Pattern ARABIC_SUFFIX = Pattern.compile("(?:ات|ه)$");
    private static final Pattern LATIN_PLURAL = Pattern.compile("(?<=\\p{IsLatin}{3})[sx]$");

    /** Words that say nothing about the listing, normalized, in French, English and Arabic. */
    private static final Set<String> STOP_WORDS = Set.of("a", "au", "aux", "avec", "d", "de", "des", "du", "en", "et",
            "l", "la", "le", "les", "ou", "par", "pour", "sur", "un", "une", "vend", "vends", "vendre", "vente",
            "an", "and", "for", "in", "of", "on", "or", "sale", "sell", "the", "with",
            "في", "من", "على", "مع", "و", "او", "للبيع", "بيع", "نبيع");

    /**
     * Words shared by many names of delegations ("Sfax Sud", "Sidi Bouzid Est"): alone, they do not name a place.
     */
    private static final Set<String> PLACE_WORDS = Set.of("ain", "ali", "bab", "ben", "beni", "bir", "bou", "cite",
            "djebel", "el", "est", "hammam", "jebel", "ksar", "medina", "menzel", "nord", "nouvelle", "oued", "ouest",
            "ouled", "ras", "sidi", "souk", "sud", "ville",
            "سيدي", "الجنوبيه", "الشماليه", "الشرقيه", "الغربيه", "منزل", "المدينه", "حمام", "بني", "بن", "بئر",
            "الجديده", "اولاد", "باب", "حي", "وادي", "عين", "راس", "قصر", "سوق");

    private final ReferentialService referentials;
    private final SearchRepository repository;
    private volatile Names names;

    QueryInterpreter(ReferentialService referentials, SearchRepository repository) {
        this.referentials = referentials;
        this.repository = repository;
    }

    SearchQuery interpret(String query) {
        List<String> words = words(query);
        Map<String, Integer> budgets = new LinkedHashMap<>();
        for (String word : words) {
            int budget = typoBudget(word);
            if (budget > 0) {
                budgets.put(word, budget);
            }
        }
        Map<String, List<String>> corrections = budgets.isEmpty() ? Map.of() : repository.corrections(budgets);
        Names known = names();
        List<SearchWord> searched = new ArrayList<>();
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            // A prefix from three characters, from two for the last word: the one being typed
            boolean prefix = word.length() >= 3 || (i == words.size() - 1 && word.length() >= 2);
            List<String> exact = List.of(operand(word, prefix));
            Set<String> terms = new LinkedHashSet<>(exact);
            for (String variant : variants(word)) {
                terms.add(operand(variant, true));
            }
            corrections.getOrDefault(word, List.of()).stream().limit(MAX_CORRECTIONS)
                    .forEach(correction -> terms.add(operand(correction, false)));
            searched.add(new SearchWord(word, List.copyOf(exact), List.copyOf(terms), known.categories(word),
                    known.governorates(word), known.delegations(word)));
        }
        return new SearchQuery(query, List.copyOf(searched));
    }

    /** The distinct normalized words of the query, without the stop words unless the query holds nothing else. */
    static List<String> words(String query) {
        List<String> all = Stream.of(SEPARATORS.split(SearchText.normalize(query)))
                // A single letter is noise; a single digit is a model ("golf 7")
                .filter(word -> word.codePointCount(0, word.length()) > 1 || DIGIT.matcher(word).find())
                .distinct().toList();
        List<String> meaningful = all.stream().filter(word -> !STOP_WORDS.contains(word)).toList();
        List<String> words = meaningful.isEmpty() ? all : meaningful;
        return words.size() > MAX_WORDS ? words.subList(0, MAX_WORDS) : words;
    }

    /** Letters that may be wrong: none in a short word nor in a number, one from 4 letters, two from 8. */
    static int typoBudget(String word) {
        if (DIGIT.matcher(word).find()) {
            return 0;
        }
        int length = word.codePointCount(0, word.length());
        return length >= 8 ? 2 : length >= 4 ? 1 : 0;
    }

    /** Other spellings of the same word, searched as prefixes: without the plural, with or without the article. */
    static List<String> variants(String word) {
        Set<String> variants = new LinkedHashSet<>();
        if (ARABIC.matcher(word).find()) {
            String bare = ARABIC_ARTICLE.matcher(word).replaceFirst("");
            if (bare.length() < 2) {
                bare = word;
            }
            String stem = ARABIC_SUFFIX.matcher(bare).replaceFirst("");
            for (String base : stem.length() >= 3 ? List.of(bare, stem) : List.of(bare)) {
                variants.add(base);
                variants.add("ال" + base);
            }
        } else {
            String singular = LATIN_PLURAL.matcher(word).replaceFirst("");
            variants.add(singular);
        }
        variants.remove(word);
        return List.copyOf(variants);
    }

    /** A {@code tsquery} operand: the term quoted (any character is safe), as a prefix or not. */
    static String operand(String term, boolean prefix) {
        return "'" + term.replace("\\", "\\\\").replace("'", "''") + "'" + (prefix ? ":*" : "");
    }

    /** Whether a query word names one word of a label: same word, its beginning, or one typing mistake away. */
    static boolean names(String word, String labelWord, int minPrefix) {
        String query = stem(word);
        String label = stem(labelWord);
        if (query.equals(label)) {
            return true;
        }
        if (query.length() >= minPrefix && label.startsWith(query)) {
            return true;
        }
        int budget = typoBudget(word);
        return budget > 0 && Math.abs(query.length() - label.length()) <= budget
                && distance(query, label) <= budget;
    }

    private static String stem(String word) {
        if (ARABIC.matcher(word).find()) {
            String bare = ARABIC_ARTICLE.matcher(word).replaceFirst("");
            String stem = ARABIC_SUFFIX.matcher(bare).replaceFirst("");
            return stem.length() >= 2 ? stem : bare.length() >= 2 ? bare : word;
        }
        return LATIN_PLURAL.matcher(word).replaceFirst("");
    }

    /** Levenshtein distance. */
    static int distance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitution = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j], current[j - 1]) + 1);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    private Names names() {
        Names current = names;
        if (current == null) {
            current = Names.of(referentials);
            names = current;
        }
        return current;
    }

    /** The normalized words of the labels of the categories and the places, read once (the referentials are fixed). */
    private record Names(Map<String, List<String>> categoryWords, Map<String, Set<String>> categoryCodes,
            Map<String, List<String>> governorateWords, Map<String, List<String>> delegationWords) {

        static Names of(ReferentialService referentials) {
            Map<String, List<String>> categoryWords = new LinkedHashMap<>();
            Map<String, Set<String>> categoryCodes = new LinkedHashMap<>();
            for (CategoryFamily family : referentials.categories()) {
                Set<String> all = new LinkedHashSet<>();
                for (Subcategory subcategory : family.subcategories()) {
                    List<String> words = new ArrayList<>(labelWords(subcategory.label(), Set.of()));
                    CategoryKeywords.BY_SUBCATEGORY.getOrDefault(subcategory.code(), List.of()).stream()
                            .flatMap(keyword -> Stream.of(SEPARATORS.split(SearchText.normalize(keyword))))
                            .filter(word -> !word.isEmpty() && !words.contains(word))
                            .forEach(words::add);
                    categoryWords.put(subcategory.code(), List.copyOf(words));
                    categoryCodes.put(subcategory.code(), Set.of(subcategory.code()));
                    all.add(subcategory.code());
                }
                categoryWords.put(family.code(), labelWords(family.label(), Set.of()));
                categoryCodes.put(family.code(), Set.copyOf(all));
            }
            Map<String, List<String>> governorateWords = new LinkedHashMap<>();
            Map<String, List<String>> delegationWords = new LinkedHashMap<>();
            for (Governorate governorate : referentials.governorates()) {
                governorateWords.put(governorate.code(), labelWords(governorate.label(), PLACE_WORDS));
                for (Delegation delegation : referentials.delegationsOf(governorate.code())) {
                    delegationWords.put(delegation.code(), labelWords(delegation.label(), PLACE_WORDS));
                }
            }
            return new Names(categoryWords, categoryCodes, governorateWords, delegationWords);
        }

        private static List<String> labelWords(Labels label, Set<String> ignored) {
            return Stream.of(label.fr(), label.ar(), label.en())
                    .flatMap(text -> Stream.of(SEPARATORS.split(SearchText.normalize(text))))
                    .filter(word -> word.length() >= 3 && !STOP_WORDS.contains(word) && !ignored.contains(word))
                    .distinct().toList();
        }

        Set<String> categories(String word) {
            Set<String> codes = new LinkedHashSet<>();
            categoryWords.forEach((code, words) -> {
                if (words.stream().anyMatch(label -> QueryInterpreter.names(word, label, 3))) {
                    codes.addAll(categoryCodes.get(code));
                }
            });
            return Set.copyOf(codes);
        }

        Set<String> governorates(String word) {
            return matching(governorateWords, word);
        }

        Set<String> delegations(String word) {
            return matching(delegationWords, word);
        }

        private static Set<String> matching(Map<String, List<String>> names, String word) {
            if (PLACE_WORDS.contains(word)) {
                return Set.of();
            }
            Set<String> codes = new LinkedHashSet<>();
            names.forEach((code, words) -> {
                // A longer beginning for a place: "bar" is not "Barraket Essahel"
                if (words.stream().anyMatch(label -> QueryInterpreter.names(word, label, 4))) {
                    codes.add(code);
                }
            });
            return Set.copyOf(codes);
        }
    }
}
