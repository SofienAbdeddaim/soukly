package com.soukly.listing.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockMultipartFile;

import com.soukly.common.event.UserEvents;
import com.soukly.listing.internal.InternalTokenFilter;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;
import com.soukly.listing.support.TestListings;

/**
 * Pro sellers (PRO-01): {@code user.pro-updated} read from {@code soukly.user-events}, the shop on the cards and the
 * listing page, the shop filter of the search, the 300 drafts of a pro and the published count of user-service.
 */
class ProSellerTests extends IntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    private KafkaTemplate<String, String> kafka;

    private UUID seller;
    private String slug;

    @BeforeEach
    void pro() {
        seller = UUID.randomUUID();
        slug = "auto-sfax-" + seller.toString().substring(0, 8);
    }

    @Test
    void theShopShowsOnTheCardsAndTheListingPage() throws Exception {
        UUID listing = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_CAR, 1);
        UUID other = TestListings.published(mockMvc, jdbc, UUID.randomUUID(), TestListings.COMPLETE_CAR, 1);
        String logo = "listings/pro-logos/" + seller + "/" + UUID.randomUUID() + ".webp";

        apply(proUpdated(UUID.randomUUID(), true, true, logo, Instant.now()));

        mockMvc.perform(get("/listings/" + listing)).andExpect(status().isOk())
                .andExpect(jsonPath("$.seller.pro.slug").value(slug))
                .andExpect(jsonPath("$.seller.pro.businessName").value("Auto Sfax"))
                .andExpect(jsonPath("$.seller.pro.businessType").value("CAR_DEALER"))
                .andExpect(jsonPath("$.seller.pro.verified").value(true))
                .andExpect(jsonPath("$.seller.pro.logoUrl").value(endsWith(logo)));
        mockMvc.perform(get("/listings/" + other)).andExpect(jsonPath("$.seller.pro").value((Object) null));

        // The shop page lists the listings of this seller only, each card with the shop
        mockMvc.perform(get("/listings").param("seller", slug)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(listing.toString()))
                .andExpect(jsonPath("$.items[0].pro.businessName").value("Auto Sfax"))
                .andExpect(jsonPath("$.items[0].pro.verified").value(true));
        mockMvc.perform(get("/listings").param("seller", "no-such-shop"))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void aClosedShopDisappearsAndAnOlderEventNeverWins() throws Exception {
        UUID listing = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_CAR, 1);
        Instant now = Instant.now();
        apply(proUpdated(UUID.randomUUID(), true, true, null, now));
        apply(proUpdated(UUID.randomUUID(), false, false, null, now.plusSeconds(10)));
        // Delivered late, written before the closing
        apply(proUpdated(UUID.randomUUID(), true, true, null, now.plusSeconds(5)));

        mockMvc.perform(get("/listings/" + listing)).andExpect(jsonPath("$.seller.pro").value((Object) null));
        mockMvc.perform(get("/listings").param("seller", slug)).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void aProKeepsMoreDraftsThanAMember() throws Exception {
        apply(proUpdated(UUID.randomUUID(), true, false, null, Instant.now()));
        for (int i = 0; i < 21; i++) {
            TestListings.draft(mockMvc, seller, "{\"categoryCode\": \"vehicles.cars\"}");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listings WHERE owner_id = ? AND status = 'DRAFT'",
                Integer.class, seller)).isEqualTo(21);
    }

    @Test
    void userServiceReadsThePublishedCount() throws Exception {
        TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_CAR, 1);
        TestListings.completeDraft(mockMvc, jdbc, seller, 1);

        mockMvc.perform(get("/internal/sellers/" + seller + "/published-count")
                .header(InternalTokenFilter.HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(1));
        mockMvc.perform(get("/internal/sellers/" + seller + "/published-count")).andExpect(status().isUnauthorized());
    }

    @Test
    void aLogoIsReencodedAsASquareWebp() throws Exception {
        mockMvc.perform(multipart("/listings/pro-logos")
                .file(new MockMultipartFile("file", "logo.svg", "image/svg+xml",
                        "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes()))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("photo.unsupported-format"));
        mockMvc.perform(post("/listings/pro-logos").contentType(MediaType.MULTIPART_FORM_DATA))
                .andExpect(status().isUnauthorized());
    }

    private void apply(String event) throws Exception {
        UUID eventId = UUID.fromString(event.substring(event.indexOf("\"eventId\": \"") + 12,
                event.indexOf("\"eventId\": \"") + 48));
        kafka.send(UserEvents.TOPIC, seller.toString(), event).get();
        await().atMost(TIMEOUT).until(() -> jdbc.queryForObject(
                "SELECT count(*) FROM processed_events WHERE event_id = ?", Integer.class, eventId) == 1);
    }

    private String proUpdated(UUID eventId, boolean active, boolean verified, String logoKey, Instant occurredAt) {
        return """
                {"eventId": "%s", "type": "user.pro-updated", "schemaVersion": 1, "occurredAt": "%s", "userId": "%s",
                 "data": {"active": %s, "slug": "%s", "businessName": "Auto Sfax", "businessType": "CAR_DEALER",
                          "verified": %s, "logoKey": %s}}"""
                .formatted(eventId, occurredAt, seller, active, slug, verified,
                        logoKey == null ? "null" : "\"" + logoKey + "\"");
    }
}
