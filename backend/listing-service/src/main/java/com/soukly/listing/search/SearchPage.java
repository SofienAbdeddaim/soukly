package com.soukly.listing.search;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Body of {@code GET /listings}.
 *
 * @param nextCursor to read the next page; absent on the last page
 * @param total      every matching listing; only on the first page (without {@code cursor})
 * @param approximate true when no listing holds every word of {@code q}: the cards hold some of them (the closest
 *                    first); absent otherwise
 */
public record SearchPage(List<SearchCard> items,
        @JsonInclude(JsonInclude.Include.NON_NULL) String nextCursor,
        @JsonInclude(JsonInclude.Include.NON_NULL) Long total,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean approximate) {

    public SearchPage(List<SearchCard> items, String nextCursor, Long total) {
        this(items, nextCursor, total, null);
    }
}
