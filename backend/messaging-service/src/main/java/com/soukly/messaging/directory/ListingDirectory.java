package com.soukly.messaging.directory;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.soukly.messaging.MessagingProperties;

/** Listings as listing-service knows them, read when a buyer writes to a seller. Never cached. */
@Component
public class ListingDirectory {

    private static final Logger log = LoggerFactory.getLogger(ListingDirectory.class);

    private final RestClient client;

    ListingDirectory(MessagingProperties properties) {
        this.client = InternalClients.of(properties.listingService().baseUrl(), properties);
    }

    /**
     * @return empty for an unknown listing
     * @throws DependencyUnavailableException listing-service did not answer
     */
    public Optional<ListingSummary> summary(UUID listingId) {
        try {
            return Optional.ofNullable(client.get().uri("/internal/listings/{id}/summary", listingId)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(ListingSummary.class));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            log.error("listing-service refused an internal call with {}", e.getStatusCode().value());
            throw new DependencyUnavailableException("listing-service", e);
        } catch (RestClientException e) {
            log.warn("listing-service is unavailable: {}", e.getClass().getSimpleName());
            throw new DependencyUnavailableException("listing-service", e);
        }
    }
}
