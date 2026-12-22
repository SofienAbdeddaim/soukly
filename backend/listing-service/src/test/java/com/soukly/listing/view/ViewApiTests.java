package com.soukly.listing.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.soukly.listing.listing.ListingLifecycle;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;
import com.soukly.listing.support.TestListings;

/** Views of a listing page: once a day per visitor, never its owner, online listings only. */
class ViewApiTests extends IntegrationTest {

    @Autowired
    private ViewService views;

    @Autowired
    private ListingLifecycle lifecycle;

    private UUID owner;
    private UUID member;

    @BeforeEach
    void newAccounts() {
        owner = UUID.randomUUID();
        member = UUID.randomUUID();
    }

    @Test
    void aVisitorCountsOnceADayAndTheCountIsShownToEveryone() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);
        UUID visitor = UUID.randomUUID();

        anonymousView(id, visitor)
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        anonymousView(id, visitor).andExpect(status().isNoContent());
        anonymousView(id, UUID.randomUUID()).andExpect(status().isNoContent());
        memberView(id, member).andExpect(status().isNoContent());
        memberView(id, member).andExpect(status().isNoContent());

        assertThat(count(id)).isEqualTo(3);
        mockMvc.perform(get("/listings/" + id)).andExpect(jsonPath("$.viewCount").value(3));
        mockMvc.perform(get("/listings/" + id).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.version").exists())
                .andExpect(jsonPath("$.viewCount").value(3));
        mockMvc.perform(get("/listings/mine").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.items[0].viewCount").value(3));

        // The next day, the same visitor counts again
        clock.advance(Duration.ofDays(1));
        anonymousView(id, visitor).andExpect(status().isNoContent());
        assertThat(count(id)).isEqualTo(4);
    }

    @Test
    void aListingNeverViewedHasZeroViews() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_CAR, 1);

        mockMvc.perform(get("/listings/" + id)).andExpect(jsonPath("$.viewCount").value(0));
        mockMvc.perform(get("/listings/mine").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(jsonPath("$.items[0].viewCount").value(0));
    }

    @Test
    void theOwnerADraftAnExpiredOrAnUnknownListingAreNeverCounted() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);
        UUID draft = TestListings.completeDraft(mockMvc, jdbc, owner, 1);

        memberView(id, owner).andExpect(status().isNoContent());
        anonymousView(draft, UUID.randomUUID()).andExpect(status().isNoContent());
        anonymousView(UUID.randomUUID(), UUID.randomUUID()).andExpect(status().isNoContent());
        mockMvc.perform(post("/listings/42/views").header(ViewController.VISITOR_HEADER, UUID.randomUUID()))
                .andExpect(status().isNoContent());
        assertThat(count(id)).isZero();
        assertThat(count(draft)).isZero();

        clock.advance(Duration.ofDays(61));
        lifecycle.run();
        anonymousView(id, UUID.randomUUID()).andExpect(status().isNoContent());
        assertThat(count(id)).isZero();
    }

    @Test
    void withoutAVisitorIdNorATokenNothingIsCounted() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);

        mockMvc.perform(post("/listings/" + id + "/views")).andExpect(status().isNoContent());
        mockMvc.perform(post("/listings/" + id + "/views").header(ViewController.VISITOR_HEADER, "not-a-uuid"))
                .andExpect(status().isNoContent());
        assertThat(count(id)).isZero();
    }

    @Test
    void anInvalidTokenIsRefusedSoThatTheFrontEndRefreshesIt() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);

        mockMvc.perform(post("/listings/" + id + "/views").header(HttpHeaders.AUTHORIZATION, "Bearer nope"))
                .andExpect(status().isUnauthorized());
        assertThat(count(id)).isZero();
    }

    @Test
    void thePurgeKeepsOnlyTodayAndYesterdayAndNeverTheCounts() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);
        UUID visitor = UUID.randomUUID();
        LocalDate today = LocalDate.ofInstant(clock.instant(), ViewService.ZONE);
        for (int daysAgo : new int[] { 0, 1, 2, 5 }) {
            jdbc.update("INSERT INTO listing_view_visitors (listing_id, visitor_id, day) VALUES (?, ?, ?)", id,
                    UUID.randomUUID(), Date.valueOf(today.minusDays(daysAgo)));
        }
        anonymousView(id, visitor);

        assertThat(views.purge()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_view_visitors WHERE listing_id = ?",
                Long.class, id)).isEqualTo(3);
        assertThat(count(id)).isEqualTo(1);
        // Still counted once today after the purge
        anonymousView(id, visitor);
        assertThat(count(id)).isEqualTo(1);
    }

    private ResultActions anonymousView(UUID id, UUID visitor) throws Exception {
        return mockMvc.perform(post("/listings/" + id + "/views").header(ViewController.VISITOR_HEADER, visitor));
    }

    private ResultActions memberView(UUID id, UUID user) throws Exception {
        // The token wins over the header: a member counts once whatever the browser sends
        return mockMvc.perform(post("/listings/" + id + "/views")
                .header(HttpHeaders.AUTHORIZATION, bearer(user))
                .header(ViewController.VISITOR_HEADER, UUID.randomUUID()));
    }

    private long count(UUID id) {
        return jdbc.queryForList("SELECT total FROM listing_view_counts WHERE listing_id = ?", Long.class, id)
                .stream().findFirst().orElse(0L);
    }

    private static String bearer(UUID user) {
        return "Bearer " + TestJwks.token(user);
    }
}
