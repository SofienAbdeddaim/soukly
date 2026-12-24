package com.soukly.listing.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.jayway.jsonpath.JsonPath;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;
import com.soukly.listing.support.TestListings;

/** Figures of the owner dashboard: the owners only; other tests share the database, so only differences count. */
class ListingStatsApiTests extends IntegrationTest {

    private static final String OWNER = "Bearer " + TestJwks.sign(TestJwks.claims(UUID.randomUUID())
            .claim("roles", List.of("USER", "OWNER")).build());

    @Test
    void onlyTheOwnersOfSouklySeeTheFigures() throws Exception {
        String member = "Bearer " + TestJwks.sign(TestJwks.claims(UUID.randomUUID())
                .claim("roles", List.of("USER")).build());

        mockMvc.perform(get("/listings/admin/stats")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/listings/admin/stats").header(HttpHeaders.AUTHORIZATION, member))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/listings/admin/stats").header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.period").value("7d"))
                .andExpect(jsonPath("$.postedPerDay.length()").value(7));
        mockMvc.perform(get("/listings/admin/stats?period=year").header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void countsThePublishedListingsAndTheViewsOfTheDay() throws Exception {
        String before = stats("today");
        UUID owner = UUID.randomUUID();
        UUID car = TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_CAR, 1);
        TestListings.published(mockMvc, jdbc, owner, TestListings.COMPLETE_FURNITURE, 1);
        TestListings.completeDraft(mockMvc, jdbc, owner, 1);
        mockMvc.perform(post("/listings/" + car + "/views").header("X-Visitor-Id", UUID.randomUUID()))
                .andExpect(status().isNoContent());
        // A renewal is not a new listing
        String seller = "Bearer " + TestJwks.token(owner);
        mockMvc.perform(post("/listings/" + car + "/deactivate").header(HttpHeaders.AUTHORIZATION, seller))
                .andExpect(status().isOk());
        mockMvc.perform(post("/listings/" + car + "/renew").header(HttpHeaders.AUTHORIZATION, seller))
                .andExpect(status().isOk());

        String after = stats("today");
        assertThat(number(after, "$.posted") - number(before, "$.posted")).isEqualTo(2);
        assertThat(number(after, "$.live") - number(before, "$.live")).isEqualTo(2);
        assertThat(number(after, "$.views") - number(before, "$.views")).isEqualTo(1);
        assertThat(number(after, "$.renewed") - number(before, "$.renewed")).isEqualTo(1);
        assertThat(number(after, "$.houseShared") - number(before, "$.houseShared")).isEqualTo(2);
        assertThat(number(after, "$.postedPerDay[0].count")).isEqualTo(number(after, "$.posted"));
        assertThat(codes(after, "$.categories")).contains("vehicles", "home");
        assertThat(codes(after, "$.governorates")).isNotEmpty();
        assertThat(JsonPath.<Object>read(stats("all"), "$.previousPosted")).isNull();
    }

    private String stats(String period) throws Exception {
        return mockMvc.perform(get("/listings/admin/stats?period=" + period).header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static long number(String json, String path) {
        return JsonPath.<Number>read(json, path).longValue();
    }

    private static List<String> codes(String json, String path) {
        return JsonPath.read(json, path + "[*].code");
    }
}
