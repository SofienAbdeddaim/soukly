package com.soukly.messaging.conversation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;
import com.soukly.messaging.support.TestServices;

/** Limits against spam (CHAT-01): 20 new conversations per 24 hours, 60 messages per hour, over moving windows. */
class ConversationLimitsTests extends IntegrationTest {

    @Test
    void aMemberStartsTwentyConversationsPerDayAtMost() throws Exception {
        UUID buyer = TestServices.member("Karim B.");
        for (int i = 0; i < 20; i++) {
            start(buyer, TestServices.onlineListing(TestServices.member("Seller " + i)), "Bonjour")
                    .andExpect(status().isCreated());
            clock.advance(Duration.ofMinutes(1));
        }

        start(buyer, TestServices.onlineListing(TestServices.member("Seller 20")), "Bonjour")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:conversation-limit-reached"))
                // The first one leaves the window 24 hours after it started, 20 minutes ago
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, Long.toString(
                        Duration.ofHours(24).minusMinutes(20).toSeconds() + 1)));

        clock.advance(Duration.ofHours(24).minusMinutes(19));
        start(buyer, TestServices.onlineListing(TestServices.member("Seller 21")), "Bonjour")
                .andExpect(status().isCreated());
    }

    @Test
    void aMemberSendsSixtyMessagesPerHourAtMost() throws Exception {
        UUID buyer = TestServices.member("Karim B.");
        UUID seller = TestServices.member("Mohamed B.");
        String conversation = JsonPath.read(start(buyer, TestServices.onlineListing(seller), "1")
                .andReturn().getResponse().getContentAsString(), "$.conversation.id");
        for (int i = 2; i <= 60; i++) {
            send(buyer, conversation, Integer.toString(i)).andExpect(status().isCreated());
        }

        send(buyer, conversation, "61")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:message-limit-reached"))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));
        // The seller is not limited by the buyer's messages
        send(seller, conversation, "Doucement !").andExpect(status().isCreated());

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        send(buyer, conversation, "61").andExpect(status().isCreated());
    }

    private ResultActions start(UUID user, UUID listingId, String body) throws Exception {
        return mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listingId + "\",\"body\":\"" + body + "\"}"));
    }

    private ResultActions send(UUID user, String conversation, String body) throws Exception {
        return mockMvc.perform(post("/conversations/" + conversation + "/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(user))
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + body + "\"}"));
    }
}
