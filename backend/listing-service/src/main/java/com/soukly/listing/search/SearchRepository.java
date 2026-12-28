package com.soukly.listing.search;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * SQL of the search. The statement is assembled from constant fragments chosen by the criteria; every value given by
 * the client, attribute codes included, is a bound parameter and never part of the SQL text.
 */
@Repository
class SearchRepository {

    private static final TypeReference<Map<String, Object>> ATTRIBUTES = new TypeReference<>() {
    };


    private final JdbcClient jdbc;
    private final JsonMapper json;

    SearchRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * The words of the published listings one or two letters away from each word of the query (typing mistakes),
     * the most frequent first.
     *
     * @param budgets letters that may be wrong, by normalized word
     */
    Map<String, List<String>> corrections(Map<String, Integer> budgets) {
        Map<String, Object> params = new HashMap<>();
        List<String> rows = new ArrayList<>();
        int index = 0;
        for (Map.Entry<String, Integer> entry : budgets.entrySet()) {
            rows.add("(CAST(:word%d AS text), CAST(:budget%d AS integer))".formatted(index, index));
            params.put("word" + index, entry.getKey());
            params.put("budget" + index, entry.getValue());
            index++;
        }
        String sql = """
                SELECT q.word, t.term
                FROM (VALUES %s) AS q (word, budget)
                JOIN search_terms t
                  ON length(t.term) BETWEEN length(q.word) - q.budget AND length(q.word) + q.budget
                 AND t.term <> q.word
                 AND levenshtein_less_equal(t.term, q.word, q.budget) <= q.budget
                ORDER BY t.listings DESC, t.term""".formatted(String.join(", ", rows));
        Map<String, List<String>> corrections = new LinkedHashMap<>();
        jdbc.sql(sql).params(params).query((rs, row) -> corrections
                .computeIfAbsent(rs.getString("word"), word -> new ArrayList<>()).add(rs.getString("term")))
                .list();
        return corrections;
    }

    /** Refreshes the words of the published listings, without blocking the searches that read them. */
    void refreshTerms() {
        jdbc.sql("REFRESH MATERIALIZED VIEW CONCURRENTLY search_terms").update();
    }

    /**
     * Matching listings, in the order of the ranking, after the cursor; at most {@code limit} rows.
     *
     * @param text    the words of {@code q}, null without text
     * @param anyWord a listing matches with one word of the query rather than all of them
     */
    List<SearchRow> page(SearchCriteria criteria, SearchQuery text, boolean anyWord, Instant now, int limit) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = filters(criteria, text, anyWord, now, params);
        ListingRankingStrategy ranking = criteria.ranking();
        if (criteria.cursor() != null) {
            where.append(" AND ").append(ranking.after());
            params.put("cursorKey", criteria.cursor().key() == null ? null
                    : ranking.bindKey(criteria.cursor().key()));
            params.put("cursorPublishedAt", Timestamp.from(criteria.cursor().publishedAt()));
            params.put("cursorId", criteria.cursor().id());
        }
        params.put("limit", limit);
        // The photos are only read for the rows of the page.
        String sql = """
                WITH page AS (
                    SELECT l.id, l.owner_id, l.title, l.category_code, l.price_mode, l.price_tnd, l.negotiable,
                           l.governorate_code, l.delegation_code, l.attributes, l.published_at,
                           %s AS rank_key
                    FROM listings l
                    WHERE %s
                    ORDER BY %s
                    LIMIT :limit)
                SELECT page.*, cover.id AS cover_id,
                       (SELECT count(*) FROM listing_photos p
                        WHERE p.listing_id = page.id AND p.status = 'READY') AS photo_count
                FROM page
                LEFT JOIN listing_photos cover
                       ON cover.listing_id = page.id AND cover.status = 'READY' AND cover.position = 0
                ORDER BY %s""".formatted(ranking.rankKey(), where, ranking.orderBy(), ranking.orderBy());
        return jdbc.sql(sql).params(params).query(this::row).list();
    }

    /** Every matching listing, whatever the page. */
    long count(SearchCriteria criteria, SearchQuery text, boolean anyWord, Instant now) {
        Map<String, Object> params = new HashMap<>();
        StringBuilder where = filters(criteria, text, anyWord, now, params);
        return jdbc.sql("SELECT count(*) FROM listings l WHERE " + where).params(params).query(Long.class).single();
    }

    private static StringBuilder filters(SearchCriteria criteria, SearchQuery text, boolean anyWord, Instant now,
            Map<String, Object> params) {
        // The literal status lets PostgreSQL use the partial indexes of the search (V9). A listing past its expiry
        // date stays PUBLISHED until the hourly task: it is hidden already.
        // A listing hidden after scam reports (ADM-01) stays out until an owner decides; a removed one is INACTIVE.
        // The listings of a suspended seller (ADM-02) are out while the suspension lasts.
        StringBuilder where = new StringBuilder("l.status = 'PUBLISHED' AND l.expires_at > :now AND NOT EXISTS "
                + "(SELECT 1 FROM listing_moderation m WHERE m.listing_id = l.id AND m.hidden_until_review)"
                + " AND NOT EXISTS (SELECT 1 FROM suspended_sellers s WHERE s.seller_id = l.owner_id)");
        params.put("now", Timestamp.from(now));
        if (text != null) {
            where.append(" AND ").append(textMatch(text, anyWord, params));
            // Used by the relevance score
            params.put("query", text.text());
            params.put("rankQuery", text.rankTsquery());
            params.put("exactQuery", text.exactTsquery());
        }
        if (criteria.sellerId() != null) {
            // Shop page of a pro (PRO-01), on the index of the listings of an owner
            where.append(" AND l.owner_id = :sellerId");
            params.put("sellerId", criteria.sellerId());
        }
        if (criteria.categoryCodes() != null) {
            where.append(" AND l.category_code IN (:categories)");
            params.put("categories", criteria.categoryCodes());
        }
        if (criteria.governorateCode() != null) {
            where.append(" AND l.governorate_code = :governorate");
            params.put("governorate", criteria.governorateCode());
        }
        if (criteria.delegationCode() != null) {
            where.append(" AND l.delegation_code = :delegation");
            params.put("delegation", criteria.delegationCode());
        }
        if (criteria.filtersPrice()) {
            where.append(" AND l.price_mode = 'FIXED'");
            if (criteria.priceMin() != null) {
                where.append(" AND l.price_tnd >= :priceMin");
                params.put("priceMin", criteria.priceMin());
            }
            if (criteria.priceMax() != null) {
                where.append(" AND l.price_tnd <= :priceMax");
                params.put("priceMax", criteria.priceMax());
            }
        }
        int index = 0;
        for (AttributeFilter filter : criteria.attributes()) {
            String code = "attr" + index + "Code";
            String value = "attr" + index + "Value";
            params.put(code, filter.code());
            switch (filter) {
                case AttributeFilter.Range range -> {
                    // Validated as whole numbers when written (ANN-01)
                    if (range.min() != null) {
                        where.append(" AND (l.attributes ->> :").append(code).append(")::bigint >= :")
                                .append(value).append("Min");
                        params.put(value + "Min", range.min());
                    }
                    if (range.max() != null) {
                        where.append(" AND (l.attributes ->> :").append(code).append(")::bigint <= :")
                                .append(value).append("Max");
                        params.put(value + "Max", range.max());
                    }
                }
                case AttributeFilter.OneOf oneOf -> {
                    where.append(" AND l.attributes ->> :").append(code).append(" IN (:").append(value).append(')');
                    params.put(value, oneOf.values());
                }
                case AttributeFilter.Is is -> {
                    where.append(" AND l.attributes ->> :").append(code).append(" = :").append(value);
                    params.put(value, Boolean.toString(is.value()));
                }
                case AttributeFilter.SameText sameText -> {
                    where.append(" AND soukly_normalize(l.attributes ->> :").append(code)
                            .append(") = soukly_normalize(:").append(value).append(')');
                    params.put(value, sameText.value());
                }
            }
            index++;
        }
        return where;
    }

    /**
     * Each word matches the title, brand, model or description through one of its terms, or names the category or
     * the place of the listing; all the words must match, or only one with {@code anyWord}.
     */
    private static String textMatch(SearchQuery text, boolean anyWord, Map<String, Object> params) {
        if (text.words().isEmpty()) {
            return "FALSE";
        }
        List<String> words = new ArrayList<>();
        int index = 0;
        for (SearchWord word : text.words()) {
            String terms = "word" + index + "Terms";
            StringBuilder match = new StringBuilder("(l.search_document @@ CAST(:").append(terms)
                    .append(" AS tsquery)");
            params.put(terms, word.tsquery());
            in(match, "l.category_code", "word" + index + "Categories", word.categoryCodes(), params);
            in(match, "l.governorate_code", "word" + index + "Governorates", word.governorates(), params);
            in(match, "l.delegation_code", "word" + index + "Delegations", word.delegations(), params);
            words.add(match.append(')').toString());
            index++;
        }
        return "(" + String.join(anyWord ? " OR " : " AND ", words) + ")";
    }

    private static void in(StringBuilder match, String column, String name, Set<String> codes,
            Map<String, Object> params) {
        if (!codes.isEmpty()) {
            match.append(" OR ").append(column).append(" IN (:").append(name).append(')');
            params.put(name, List.copyOf(codes));
        }
    }

    private SearchRow row(ResultSet rs, int row) throws SQLException {
        long price = rs.getLong("price_tnd");
        Long priceTnd = rs.wasNull() ? null : price;
        return new SearchRow(rs.getObject("id", UUID.class), rs.getObject("owner_id", UUID.class), rs.getString("title"), rs.getString("category_code"),
                rs.getString("price_mode"), priceTnd, rs.getBoolean("negotiable"), rs.getString("governorate_code"),
                rs.getString("delegation_code"), json.readValue(rs.getString("attributes"), ATTRIBUTES),
                rs.getTimestamp("published_at").toInstant(), rs.getObject("rank_key"),
                rs.getObject("cover_id", UUID.class), rs.getInt("photo_count"));
    }
}
