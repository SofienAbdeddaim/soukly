package com.soukly.listing.search;

import org.springframework.stereotype.Component;

/**
 * {@code relevance}: full text score of every term of the query (title, brand and model above description), counted
 * again for the words as typed (above their corrections), plus the trigram word similarity of the whole query with the
 * title, then the latest publications; the default with {@code q}. The score is a {@code float8} computed from the
 * same values at every page, and written exactly in the cursor (shortest decimal that reads back to the same double).
 */
@Component
class RelevanceRanking extends KeysetRankingStrategy {

    static final String SCORE = """
            (ts_rank(l.search_document, CAST(:rankQuery AS tsquery))
             + ts_rank(l.search_document, CAST(:exactQuery AS tsquery))
             + word_similarity(soukly_normalize(:query), soukly_normalize(l.title)))::float8""";

    RelevanceRanking() {
        super("relevance", SCORE, true);
    }

    @Override
    public boolean requiresQuery() {
        return true;
    }

    @Override
    public Number cursorKey(Object rankKey) {
        return ((Number) rankKey).doubleValue();
    }

    @Override
    public Object bindKey(Number cursorKey) {
        if (!(cursorKey instanceof Double) || !Double.isFinite(cursorKey.doubleValue())) {
            throw new IllegalArgumentException("A finite score is expected");
        }
        return cursorKey;
    }
}
