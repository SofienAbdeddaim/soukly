package com.soukly.listing.view;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Erases the visitors of the past days every hour ({@code soukly.listing.views.purge-interval}). */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
class ViewPurge {

    private static final Logger log = LoggerFactory.getLogger(ViewPurge.class);

    private final ViewService views;

    ViewPurge(ViewService views) {
        this.views = views;
    }

    @Scheduled(fixedDelayString = "${soukly.listing.views.purge-interval:PT1H}",
            initialDelayString = "${soukly.listing.views.purge-initial-delay:PT5M}")
    void purge() {
        int erased = views.purge();
        if (erased > 0) {
            log.debug("View purge: {} past visitor row(s) erased", erased);
        }
    }
}
