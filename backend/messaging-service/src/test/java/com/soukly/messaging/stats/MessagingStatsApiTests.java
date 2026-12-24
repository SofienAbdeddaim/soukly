package com.soukly.messaging.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.jayway.jsonpath.JsonPath;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;

/** Figures of the owner dashboard: the owners only; other tests share the database, so only differences count. */
class MessagingStatsApiTests extends IntegrationTest {

    private static final String OWNER = "Bearer " + TestJwks.sign(TestJwks.claims(UUID.randomUUID())
            .claim("roles", List.of("USER", "OWNER")).build());

    @Test
    void onlyTheOwnersOfSouklySeeTheFigures() throws Exception {
        mockMvc.perform(get("/conversations/admin/stats")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/conversations/admin/stats")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/conversations/admin/stats?period=30d").header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.period").value("30d"));
        mockMvc.perform(get("/conversations/admin/stats?period=week").header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isBadRequest());
    }

    @Test
    void countsTheConversationsTheMessagesAndTheReportsOfThePeriod() throws Exception {
        String before = stats("today");
        UUID conversation = conversation(clock.instant().minusSeconds(60));
        message(conversation);
        message(conversation);
        jdbc.update("""
                INSERT INTO reports (conversation_id, reporter_id, reported_id, reason, created_at)
                VALUES (?, ?, ?, 'SPAM', ?)""", conversation, UUID.randomUUID(), UUID.randomUUID(),
                Timestamp.from(clock.instant()));
        // Older than today: not counted for today
        conversation(clock.instant().minus(Duration.ofDays(3)));

        String after = stats("today");
        assertThat(diff(before, after, "$.conversations")).isEqualTo(1);
        assertThat(diff(before, after, "$.messages")).isEqualTo(2);
        assertThat(diff(before, after, "$.reports")).isEqualTo(1);
        assertThat(diff(before, after, "$.totalReports")).isEqualTo(1);
        assertThat(JsonPath.<Object>read(stats("all"), "$.previousConversations")).isNull();
    }

    private UUID conversation(java.time.Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO conversations (id, listing_id, buyer_id, seller_id, listing_status, created_at)
                VALUES (?, ?, ?, ?, 'PUBLISHED', ?)""", id, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                Timestamp.from(createdAt));
        return id;
    }

    private void message(UUID conversation) {
        jdbc.update("""
                INSERT INTO messages (id, conversation_id, sender_id, body, created_at)
                VALUES (?, ?, ?, 'Bonjour, toujours disponible ?', ?)""", UUID.randomUUID(), conversation,
                UUID.randomUUID(), Timestamp.from(clock.instant()));
    }

    private String stats(String period) throws Exception {
        return mockMvc.perform(get("/conversations/admin/stats?period=" + period)
                .header(HttpHeaders.AUTHORIZATION, OWNER))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static long diff(String before, String after, String path) {
        return JsonPath.<Number>read(after, path).longValue() - JsonPath.<Number>read(before, path).longValue();
    }
}
