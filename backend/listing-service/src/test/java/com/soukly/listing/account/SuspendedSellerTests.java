package com.soukly.listing.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;

import com.soukly.common.event.UserEvents;
import com.soukly.listing.internal.InternalTokenFilter;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestListings;

/**
 * Listings of a suspended seller (ADM-02): {@code user.suspended} takes them out of the search and makes them answer
 * {@code 410}, {@code user.reinstated} brings back the ones that did not expire.
 */
class SuspendedSellerTests extends IntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private UUID seller;

    @BeforeEach
    void seller() {
        seller = UUID.randomUUID();
    }

    @Test
    void theListingsLeaveTheSearchWhileTheSuspensionLastsThenComeBack() throws Exception {
        UUID listing = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        mockMvc.perform(get("/listings/" + listing)).andExpect(status().isOk());
        long before = total();

        UUID suspended = UUID.randomUUID();
        send(suspended, UserEvents.SUSPENDED, "{\"until\": \"" + Instant.now().plus(Duration.ofDays(7)) + "\"}");
        awaitProcessed(suspended);

        mockMvc.perform(get("/listings/" + listing)).andExpect(status().isGone());
        assertThat(total()).isEqualTo(before - 1);
        mockMvc.perform(get("/internal/listings/" + listing + "/summary")
                .header(InternalTokenFilter.HEADER, INTERNAL_TOKEN))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.online").value(false));
        // The status is kept: nothing to undo but the suspension
        assertThat(jdbc.queryForObject("SELECT status FROM listings WHERE id = ?", String.class, listing))
                .isEqualTo("PUBLISHED");

        UUID reinstated = UUID.randomUUID();
        send(reinstated, UserEvents.REINSTATED, "{}");
        awaitProcessed(reinstated);

        mockMvc.perform(get("/listings/" + listing)).andExpect(status().isOk());
        assertThat(total()).isEqualTo(before);
    }

    @Test
    void aPermanentSuspensionHasNoEnd() throws Exception {
        UUID listing = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        UUID suspended = UUID.randomUUID();
        send(suspended, UserEvents.SUSPENDED, "{\"until\": null}");
        awaitProcessed(suspended);

        assertThat(jdbc.queryForObject("SELECT suspended_until FROM suspended_sellers WHERE seller_id = ?",
                Instant.class, seller)).isNull();
        mockMvc.perform(get("/listings/" + listing)).andExpect(status().isGone());
    }

    private long total() throws Exception {
        String body = mockMvc.perform(get("/listings")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        return Long.parseLong(body.replaceAll("(?s).*\"total\":(\\d+).*", "$1"));
    }

    private void send(UUID eventId, String type, String data) throws Exception {
        kafka.send(UserEvents.TOPIC, seller.toString(), """
                {"eventId": "%s", "type": "%s", "schemaVersion": 1, "occurredAt": "%s", "userId": "%s", "data": %s}"""
                .formatted(eventId, type, Instant.now(), seller, data)).get();
    }

    private void awaitProcessed(UUID eventId) {
        await().atMost(TIMEOUT).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId) == 1);
    }
}
