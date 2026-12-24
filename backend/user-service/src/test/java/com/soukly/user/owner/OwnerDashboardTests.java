package com.soukly.user.owner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.nimbusds.jwt.SignedJWT;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;
import com.soukly.user.traffic.TrafficService;

import tools.jackson.databind.json.JsonMapper;

/** The owner dashboard: who sees it, the visit pings and the figures of user-service. */
class OwnerDashboardTests extends IntegrationTest {

    private static final String PASSWORD = "Jasmin-Carthage-2026";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private TrafficService traffic;

    @Test
    void anOwnerGetsTheOwnerRoleAndOthersDoNot() throws Exception {
        createAccount(OWNER_EMAIL, PASSWORD, "ACTIVE");
        createAccount("amira@example.tn", PASSWORD, "ACTIVE");

        String ownerBody = login(OWNER_EMAIL).andExpect(jsonPath("$.user.owner").value(true))
                .andReturn().getResponse().getContentAsString();
        String memberBody = login("amira@example.tn").andExpect(jsonPath("$.user.owner").value(false))
                .andReturn().getResponse().getContentAsString();

        assertThat(roles(ownerBody)).containsExactly("USER", "OWNER");
        assertThat(roles(memberBody)).containsExactly("USER");
    }

    @Test
    void onlyAnOwnerSeesTheFigures() throws Exception {
        createAccount(OWNER_EMAIL, PASSWORD, "ACTIVE");
        createAccount("amira@example.tn", PASSWORD, "ACTIVE");

        mockMvc.perform(get("/users/admin/stats")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/users/admin/stats").header(HttpHeaders.AUTHORIZATION, bearer("amira@example.tn")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/users/admin/stats").header(HttpHeaders.AUTHORIZATION, bearer(OWNER_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.period").value("7d"));
        mockMvc.perform(get("/users/admin/stats?period=year").header(HttpHeaders.AUTHORIZATION, bearer(OWNER_EMAIL)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void visitorsAreCountedOncePerDayAndOnlineForTwoMinutes() throws Exception {
        createAccount(OWNER_EMAIL, PASSWORD, "ACTIVE");
        String owner = bearer(OWNER_EMAIL);
        String phone = UUID.randomUUID().toString();
        String app = UUID.randomUUID().toString();
        String computer = UUID.randomUUID().toString();

        ping("{\"visitorId\":\"" + phone + "\",\"platform\":\"web\",\"device\":\"mobile\",\"source\":\"facebook\"}");
        ping("{\"visitorId\":\"" + phone + "\",\"platform\":\"web\",\"device\":\"mobile\"}");
        ping("{\"visitorId\":\"" + app + "\",\"platform\":\"app\",\"device\":\"mobile\",\"source\":\"nope\"}");
        ping("{\"visitorId\":\"" + computer + "\",\"platform\":\"web\",\"device\":\"desktop\",\"source\":\"google\"}");
        // Ignored: no or invalid visitor id, no body
        ping("{\"platform\":\"web\"}");
        ping("{\"visitorId\":\"not-a-uuid\"}");
        mockMvc.perform(post("/traffic/pings")).andExpect(status().isNoContent());

        stats(owner, "today")
                .andExpect(jsonPath("$.visitors.total").value(3))
                .andExpect(jsonPath("$.visitors.web").value(2))
                .andExpect(jsonPath("$.visitors.app").value(1))
                .andExpect(jsonPath("$.visitors.mobile").value(2))
                .andExpect(jsonPath("$.visitors.desktop").value(1))
                .andExpect(jsonPath("$.visitors.perDay.length()").value(1))
                .andExpect(jsonPath("$.visitors.perDay[0].count").value(3))
                .andExpect(jsonPath("$.visitors.sources.length()").value(3))
                .andExpect(jsonPath("$.online.total").value(3))
                .andExpect(jsonPath("$.online.app").value(1))
                .andExpect(jsonPath("$.app.devices").value(1))
                .andExpect(jsonPath("$.app.newDevices").value(1))
                .andExpect(jsonPath("$.accounts.total").value(1))
                .andExpect(jsonPath("$.accounts.created").value(1));

        // Three minutes later nobody is online; the next day the same phone counts again
        clock.advance(Duration.ofMinutes(3));
        stats(owner, "today").andExpect(jsonPath("$.online.total").value(0));
        clock.advance(Duration.ofDays(1));
        ping("{\"visitorId\":\"" + phone + "\"}");
        // The access token lasts 15 minutes
        owner = bearer(OWNER_EMAIL);
        stats(owner, "7d")
                .andExpect(jsonPath("$.visitors.total").value(3))
                .andExpect(jsonPath("$.visitors.perDay.length()").value(7))
                .andExpect(jsonPath("$.visitors.perDay[6].count").value(1))
                .andExpect(jsonPath("$.visitors.perDay[5].count").value(3))
                .andExpect(jsonPath("$.online.total").value(1));
        stats(owner, "today")
                .andExpect(jsonPath("$.visitors.total").value(1))
                .andExpect(jsonPath("$.visitors.previousTotal").value(3))
                .andExpect(jsonPath("$.app.newDevices").value(0));
        stats(owner, "all")
                .andExpect(jsonPath("$.visitors.total").value(3))
                .andExpect(jsonPath("$.visitors.previousTotal").doesNotExist())
                .andExpect(jsonPath("$.visitors.perDay.length()").value(0));
    }

    @Test
    void theVisitorIdIsStoredOnlyAsItsHash() throws Exception {
        String visitor = UUID.randomUUID().toString();
        ping("{\"visitorId\":\"" + visitor + "\"}");

        byte[] hash = jdbc.queryForObject("SELECT visitor_hash FROM traffic_devices", byte[].class);
        assertThat(hash).hasSize(32);
        assertThat(new String(hash, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(visitor);
    }

    @Test
    void thePurgeErasesWhatIsOlderThanTheRetention() throws Exception {
        ping("{\"visitorId\":\"" + UUID.randomUUID() + "\"}");
        clock.advance(Duration.ofDays(401));
        ping("{\"visitorId\":\"" + UUID.randomUUID() + "\"}");

        assertThat(traffic.purge()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM traffic_visits", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM traffic_devices", Long.class)).isEqualTo(1);
    }

    private void ping(String body) throws Exception {
        mockMvc.perform(post("/traffic/pings").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
    }

    private ResultActions stats(String bearer, String period) throws Exception {
        return mockMvc.perform(get("/users/admin/stats?period=" + period).header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk());
    }

    private ResultActions login(String email) throws Exception {
        return new SessionCalls(mockMvc).login(email, PASSWORD).andExpect(status().isOk());
    }

    private String bearer(String email) throws Exception {
        String body = login(email).andReturn().getResponse().getContentAsString();
        return "Bearer " + JSON.readTree(body).get("accessToken").asString();
    }

    private static java.util.List<String> roles(String body) throws Exception {
        return SignedJWT.parse(JSON.readTree(body).get("accessToken").asString()).getJWTClaimsSet()
                .getStringListClaim("roles");
    }
}
