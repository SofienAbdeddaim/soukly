package com.soukly.user.pro;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.OptionalLong;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.soukly.user.internal.InternalApiProperties;

/**
 * Published listings of a seller, read from listing-service ({@code GET /internal/sellers/{id}/published-count}) with
 * the shared {@code X-Internal-Token}: the badge needs at least one (PRO-01).
 */
@Component
class ListingCounts {

    private static final Logger log = LoggerFactory.getLogger(ListingCounts.class);

    private final RestClient client;

    ListingCounts(@Value("${soukly.user.listing-service.base-url:http://localhost:8082}") String baseUrl,
            InternalApiProperties internalApi) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder()
                .requestFactory(requests)
                .baseUrl(baseUrl)
                .defaultHeader("X-Internal-Token", internalApi.token() == null ? "" : internalApi.token())
                .build();
    }

    /** Empty when listing-service did not answer. */
    OptionalLong published(UUID sellerId) {
        try {
            Count count = client.get().uri("/internal/sellers/{id}/published-count", sellerId)
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(Count.class);
            return count == null ? OptionalLong.empty() : OptionalLong.of(count.count());
        } catch (RestClientException e) {
            log.warn("listing-service did not answer the published count: {}", e.getClass().getSimpleName());
            return OptionalLong.empty();
        }
    }

    record Count(long count) {
    }
}
