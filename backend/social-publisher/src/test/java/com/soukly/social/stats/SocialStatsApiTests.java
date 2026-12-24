package com.soukly.social.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.jayway.jsonpath.JsonPath;
import com.soukly.social.support.IntegrationTest;
import com.soukly.social.support.TestJwks;

/** Figures of the owner dashboard: the owners only; other tests share the database, so only differences count. */
class SocialStatsApiTests extends IntegrationTest {

    private static final String OWNER = "Bearer " + TestJwks.sign(TestJwks.claims(UUID.randomUUID())
            .claim("roles", List.of("USER", "OWNER")).build());

    @Test
    void onlyTheOwnersOfSouklySeeTheFigures() throws Exception {
        mockMvc.perform(get("/social/admin/stats")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/social/admin/stats")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/social/admin/stats").header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    @Test
    void countsThePublishedAndFailedPostsOfThePeriodByNetwork() throws Exception {
        String before = stats("today");
        Instant now = clock.instant();
        insert("social_posts", "FACEBOOK", "PUBLISHED", now);
        insert("social_posts", "FACEBOOK", "PUBLISHED", now.minus(Duration.ofDays(3)));
        insert("social_posts", "INSTAGRAM", "FAILED", now);
        insert("social_posts", "INSTAGRAM", "PENDING", now);
        insert("house_posts", "FACEBOOK", "PUBLISHED", now);

        String after = stats("today");
        assertThat(diff(before, after, "$.sellers.facebook.published")).isEqualTo(1);
        assertThat(diff(before, after, "$.sellers.instagram.failed")).isEqualTo(1);
        assertThat(diff(before, after, "$.sellers.instagram.published")).isZero();
        assertThat(diff(before, after, "$.house.facebook.published")).isEqualTo(1);
    }

    private void insert(String table, String network, String status, Instant at) {
        Timestamp time = Timestamp.from(at);
        jdbc.update("INSERT INTO " + table + """
                 (id, listing_id, user_id, network, status, content, created_at, updated_at, published_at)
                VALUES (?, ?, ?, ?, ?, '{"title":"Peugeot 208 Allure"}'::jsonb, ?, ?, ?)""", UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), network, status, time, time,
                "PUBLISHED".equals(status) ? time : null);
    }

    private String stats(String period) throws Exception {
        return mockMvc.perform(get("/social/admin/stats?period=" + period).header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static long diff(String before, String after, String path) {
        return JsonPath.<Number>read(after, path).longValue() - JsonPath.<Number>read(before, path).longValue();
    }
}
