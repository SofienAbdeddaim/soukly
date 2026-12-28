package com.soukly.user.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;
import com.soukly.user.support.TestSmtpServer;

import jakarta.mail.internet.MimeMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Suspension, lift and warning of an account by the owners (ADM-02). */
class AccountModerationTests extends IntegrationTest {

    private static final String PASSWORD = "Jasmin-Carthage-2026";
    private static final String MEMBER_EMAIL = "sami@example.tn";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private ReinstatementJob job;

    private UUID memberId;
    private UUID ownerId;

    @BeforeEach
    void accounts() {
        ownerId = createAccount(OWNER_EMAIL, PASSWORD, "ACTIVE");
        memberId = createAccount(MEMBER_EMAIL, PASSWORD, "ACTIVE");
    }

    @Test
    void suspendingSignsOutEverywhereRefusesTheLoginAndSendsTheEvent() throws Exception {
        SessionCalls sessions = new SessionCalls(mockMvc);
        MvcResult login = sessions.login(MEMBER_EMAIL, PASSWORD).andExpect(status().isOk()).andReturn();
        String refreshToken = SessionCalls.refreshToken(login);
        String owner = bearer(OWNER_EMAIL);
        Instant now = clock.instant();

        suspend(owner, memberId, "DAYS_30", "Scam: payment asked in advance")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspension.reason").value("Scam: payment asked in advance"))
                .andExpect(jsonPath("$.history[0].action").value("SUSPEND"))
                .andExpect(jsonPath("$.history[0].actorId").value(ownerId.toString()));

        // Every session is revoked
        sessions.refresh(refreshToken, FRONT_ORIGIN).andExpect(status().isUnauthorized());
        // The login says until when, never why
        String body = sessions.login(MEMBER_EMAIL, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:account-suspended"))
                .andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JSON.readTree(body).get("suspendedUntil").asString()))
                .isEqualTo(now.plus(Duration.ofDays(30)));
        assertThat(body).doesNotContain("Scam");

        JsonNode event = lastEvent();
        assertThat(event.get("type").asString()).isEqualTo("user.suspended");
        assertThat(event.get("userId").asString()).isEqualTo(memberId.toString());
        assertThat(Instant.parse(event.get("data").get("until").asString())).isEqualTo(now.plus(Duration.ofDays(30)));
        assertThat(event.toString()).doesNotContain("Scam");

        MimeMessage email = SMTP.awaitEmail(found -> TestSmtpServer.part(found, "text/plain").contains("حتى"));
        assertThat(email.getAllRecipients()[0].toString()).isEqualTo(MEMBER_EMAIL);
        assertThat(TestSmtpServer.part(email, "text/plain")).doesNotContain("Scam");
    }

    @Test
    void aSuspendedSellerIsUnknownToTheOtherServices() throws Exception {
        suspend(bearer(OWNER_EMAIL), memberId, "PERMANENT", "Abuse").andExpect(status().isOk());

        mockMvc.perform(get("/internal/users/" + memberId + "/public-profile").header("X-Internal-Token",
                INTERNAL_TOKEN)).andExpect(status().isNotFound());
        mockMvc.perform(get("/internal/users/" + memberId + "/contact").header("X-Internal-Token", INTERNAL_TOKEN))
                .andExpect(status().isNotFound());
        new SessionCalls(mockMvc).login(MEMBER_EMAIL, PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.suspendedUntil").isEmpty());
    }

    @Test
    void aTimedSuspensionEndsByItselfAndSendsReinstated() throws Exception {
        suspend(bearer(OWNER_EMAIL), memberId, "DAYS_7", "Spam").andExpect(status().isOk());
        clock.advance(Duration.ofDays(7).plusMinutes(1));

        // Login works at once, before the job
        new SessionCalls(mockMvc).login(MEMBER_EMAIL, PASSWORD).andExpect(status().isOk());

        job.run();
        assertThat(lastEvent().get("type").asString()).isEqualTo("user.reinstated");
        assertThat(jdbc.queryForObject("SELECT suspended_at FROM users WHERE id = ?", Instant.class, memberId))
                .isNull();
        // Ran again: nothing more
        int events = jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class);
        job.run();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class)).isEqualTo(events);
        member(bearer(OWNER_EMAIL), memberId)
                .andExpect(jsonPath("$.suspension").isEmpty())
                .andExpect(jsonPath("$.history[0].action").value("REINSTATE"))
                .andExpect(jsonPath("$.history[0].actorId").isEmpty());
    }

    @Test
    void anOwnerLiftsASuspensionEarly() throws Exception {
        String owner = bearer(OWNER_EMAIL);
        suspend(owner, memberId, "PERMANENT", "Scam").andExpect(status().isOk());
        lift(owner, memberId).andExpect(status().isOk()).andExpect(jsonPath("$.suspension").isEmpty())
                .andExpect(jsonPath("$.history[0].action").value("LIFT"));
        assertThat(lastEvent().get("type").asString()).isEqualTo("user.reinstated");
        new SessionCalls(mockMvc).login(MEMBER_EMAIL, PASSWORD).andExpect(status().isOk());

        lift(owner, memberId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("not-suspended"));
    }

    @Test
    void warningEmailsTheMemberWithoutSuspending() throws Exception {
        UUID conversation = UUID.randomUUID();
        mockMvc.perform(post("/users/admin/users/" + memberId + "/warn")
                .header(HttpHeaders.AUTHORIZATION, bearer(OWNER_EMAIL)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":\"" + conversation + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspension").isEmpty())
                .andExpect(jsonPath("$.history[0].action").value("WARN"))
                .andExpect(jsonPath("$.history[0].conversationId").value(conversation.toString()));
        SMTP.awaitEmail(found -> subject(found).equals("تمّ الإبلاغ عن رسائلك"));
        new SessionCalls(mockMvc).login(MEMBER_EMAIL, PASSWORD).andExpect(status().isOk());
    }

    @Test
    void ownersCannotBeSuspendedAndTheReasonIsRequired() throws Exception {
        String owner = bearer(OWNER_EMAIL);
        suspend(owner, ownerId, "DAYS_7", "Test").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("cannot-moderate-owner"));
        suspend(owner, memberId, "DAYS_7", "  ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("reason.required"));
        suspend(owner, memberId, null, "Spam").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("duration.required"));
        suspend(owner, UUID.randomUUID(), "DAYS_7", "Spam").andExpect(status().isNotFound());
    }

    @Test
    void membersCannotModerate() throws Exception {
        String member = bearer(MEMBER_EMAIL);
        member(member, ownerId).andExpect(status().isForbidden());
        suspend(member, ownerId, "DAYS_7", "Spam").andExpect(status().isForbidden());
    }

    @Test
    void aPasswordResetDoesNotOpenASessionOfASuspendedAccount() throws Exception {
        suspend(bearer(OWNER_EMAIL), memberId, "DAYS_30", "Scam").andExpect(status().isOk());
        mockMvc.perform(post("/users/password/forgot").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + MEMBER_EMAIL + "\"}")).andExpect(status().isAccepted());
        String token = TestSmtpServer.token(SMTP.awaitEmail(found -> TestSmtpServer.part(found, "text/plain")
                .contains("reset-password")));
        mockMvc.perform(post("/users/password/reset").header(HttpHeaders.ORIGIN, FRONT_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"Another-Jasmin-2027\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:account-suspended"));
        new SessionCalls(mockMvc).login(MEMBER_EMAIL, PASSWORD).andExpect(status().isForbidden());
    }

    private ResultActions suspend(String bearer, UUID id, String duration, String reason) throws Exception {
        String body = duration == null ? "{\"reason\":\"" + reason + "\"}"
                : "{\"duration\":\"" + duration + "\",\"reason\":\"" + reason + "\"}";
        return mockMvc.perform(post("/users/admin/users/" + id + "/suspend").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions lift(String bearer, UUID id) throws Exception {
        return mockMvc.perform(post("/users/admin/users/" + id + "/lift").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions member(String bearer, UUID id) throws Exception {
        return mockMvc.perform(get("/users/admin/users/" + id).header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private JsonNode lastEvent() {
        List<String> payloads = jdbc.queryForList(
                "SELECT payload::text FROM outbox_events ORDER BY sequence DESC LIMIT 1", String.class);
        return JSON.readTree(payloads.getFirst());
    }

    private String bearer(String email) throws Exception {
        String body = new SessionCalls(mockMvc).login(email, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JSON.readTree(body).get("accessToken").asString();
    }

    private static String subject(MimeMessage email) {
        try {
            return email.getSubject();
        } catch (jakarta.mail.MessagingException e) {
            throw new IllegalStateException(e);
        }
    }
}
