package com.soukly.listing.search;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Keeps the words that correct the typing mistakes in step with the published listings
 * ({@code soukly.listing.search.terms-refresh-interval}).
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SearchTermsRefresh {

    private final SearchRepository repository;

    SearchTermsRefresh(SearchRepository repository) {
        this.repository = repository;
    }

    @Scheduled(fixedDelayString = "${soukly.listing.search.terms-refresh-interval:PT5M}",
            initialDelayString = "${soukly.listing.search.terms-refresh-initial-delay:PT1M}")
    void refresh() {
        repository.refreshTerms();
    }
}
