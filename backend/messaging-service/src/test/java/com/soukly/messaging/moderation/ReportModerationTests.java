package com.soukly.messaging.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.soukly.common.event.UserEvents;
import com.soukly.messaging.support.Conversations;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;
import com.soukly.messaging.support.TestRedpanda;
import com.soukly.messaging.support.TestServices;

/** The reported conversations in the admin area, and the suspended members (ADM-02). */
@ExtendWith(OutputCaptureExtension.class)
class ReportModerationTests extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);
    private static final UUID OWNER_ID = UUID.randomUUID();
    private static final String OWNER = "Bearer " + TestJwks.sign(TestJwks.claims(OWNER_ID)
            .claim("roles", List.of("USER", "OWNER")).build());

    private Conversations api;
    private UUID buyer;
    private UUID seller;
    private UUID listing;

    @BeforeEach
    void members() {
        api = new Conversations(mockMvc);
        buyer = TestServices.member("Karim B.");
        seller = TestServices.member("Sami B.");
        listing = TestServices.onlineListing(seller);
    }

    @Test
    void theOwnerReadsTheLast30MessagesOfAReportedConversationOnly(CapturedOutput output) throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour, toujours dispo ?");
        for (int i = 1; i <= 34; i++) {
            api.send(i % 2 == 0 ? buyer : seller, conversation, "Message " + i).andExpect(status().isCreated());
        }
        String other = api.started(TestServices.member("Sana K."), listing, "Autre conversation");
        api.report(buyer, conversation, "{\"reason\":\"SCAM\"}").andExpect(status().isOk());

        String body = detail(conversation)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reportedId").value(seller.toString()))
                .andExpect(jsonPath("$.seller.displayName").value("Sami B."))
                .andExpect(jsonPath("$.buyer.displayName").value("Karim B."))
                .andExpect(jsonPath("$.messages.length()").value(30))
                .andExpect(jsonPath("$.messages[29].body").value("Message 34"))
                .andExpect(jsonPath("$.messages[0].body").value("Message 5"))
                .andExpect(jsonPath("$.messageCount").value(35))
                .andExpect(jsonPath("$.reports[0].reason").value("SCAM"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("Bonjour, toujours dispo").doesNotContain("Autre conversation");
        // An unreported conversation of the same member is never shown
        detail(other).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM moderation_actions WHERE conversation_id = ?::uuid"
                + " AND action = 'VIEW' AND actor_id = ?", Integer.class, conversation, OWNER_ID)).isEqualTo(1);
        // Never the contents in the log
        assertThat(output.getAll()).doesNotContain("Message 34");
    }

    @Test
    void theQueueGroupsTheOpenReportsByMemberAndDismissingEmptiesIt() throws Exception {
        String first = api.started(buyer, listing, "Bonjour");
        UUID secondBuyer = TestServices.member("Sana K.");
        String second = api.started(secondBuyer, listing, "Bonjour");
        api.report(buyer, first, "{\"reason\":\"SCAM\"}").andExpect(status().isOk());
        api.report(secondBuyer, second, "{\"reason\":\"SCAM\"}").andExpect(status().isOk());

        queue().andExpect(status().isOk())
                .andExpect(jsonPath("$.members[?(@.memberId == '%s')].reporters", seller).value(2))
                .andExpect(jsonPath("$.members[?(@.memberId == '%s')].reasons.SCAM", seller).value(2))
                .andExpect(jsonPath("$.members[?(@.memberId == '%s')].displayName", seller).value("Sami B."))
                .andExpect(jsonPath("$.members[?(@.memberId == '%s')].conversations.length()", seller).value(2));

        decide(first, "dismiss").andExpect(status().isNoContent());
        decide(first, "dismiss").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("no-open-report"));
        decide(second, "warned").andExpect(status().isNoContent());
        queue().andExpect(jsonPath("$.members[?(@.memberId == '%s')]", seller).isEmpty());

        // A new report opens it again
        api.report(buyer, first, "{\"reason\":\"ABUSE\"}").andExpect(status().isOk());
        queue().andExpect(jsonPath("$.members[?(@.memberId == '%s')].reasons.ABUSE", seller).value(1));
    }

    @Test
    void aSuspendedMemberCanNoLongerWriteNorBeWrittenToUntilReinstated() throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour");
        api.report(buyer, conversation, "{\"reason\":\"SCAM\"}").andExpect(status().isOk());

        UUID suspended = UUID.randomUUID();
        TestRedpanda.send(UserEvents.TOPIC, seller.toString(), """
                {"eventId":"%s","type":"user.suspended","schemaVersion":1,"occurredAt":"%s","userId":"%s",
                 "data":{"until":null}}
                """.formatted(suspended, clock.instant(), seller));
        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.closed").value("member-unavailable")));
        api.send(buyer, conversation, "Allo ?").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:conversation-closed"));
        api.send(seller, conversation, "Payez").andExpect(status().isConflict());
        // A token issued before the suspension cannot start a conversation either
        api.start(seller, TestServices.onlineListing(buyer), "Bonjour").andExpect(status().isConflict());
        // Its open reports are decided by the suspension
        assertThat(jdbc.queryForObject("SELECT status FROM reports WHERE conversation_id = ?::uuid", String.class,
                conversation)).isEqualTo("SUSPENDED");

        TestRedpanda.send(UserEvents.TOPIC, seller.toString(), """
                {"eventId":"%s","type":"user.reinstated","schemaVersion":1,"occurredAt":"%s","userId":"%s",
                 "data":{}}
                """.formatted(UUID.randomUUID(), clock.instant(), seller));
        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.closed").doesNotExist()));
        api.send(buyer, conversation, "Merci").andExpect(status().isCreated());
    }

    @Test
    void aMemberCannotReadTheReports() throws Exception {
        mockMvc.perform(get("/conversations/admin/reports")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(buyer)))
                .andExpect(status().isForbidden());
    }

    private ResultActions queue() throws Exception {
        return mockMvc.perform(get("/conversations/admin/reports").header(HttpHeaders.AUTHORIZATION, OWNER));
    }

    private ResultActions detail(String conversation) throws Exception {
        return mockMvc.perform(get("/conversations/admin/reports/" + conversation)
                .header(HttpHeaders.AUTHORIZATION, OWNER));
    }

    private ResultActions decide(String conversation, String action) throws Exception {
        return mockMvc.perform(post("/conversations/admin/reports/" + conversation + "/" + action)
                .header(HttpHeaders.AUTHORIZATION, OWNER));
    }
}
