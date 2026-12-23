package com.soukly.messaging.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;
import com.soukly.common.event.MessageEvents;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;
import com.soukly.messaging.support.TestRedpanda;
import com.soukly.messaging.support.TestServices;

/** {@code message.sent} and {@code conversation.read} reach {@code soukly.message-events} through the outbox (CHAT-03). */
class MessageEventTests extends IntegrationTest {

    private UUID buyer;
    private UUID seller;
    private UUID listing;

    @BeforeEach
    void members() {
        buyer = TestServices.member("Karim B.");
        seller = TestServices.member("Mohamed B.");
        listing = TestServices.onlineListing(seller);
    }

    @Test
    void aMessageIsAnnouncedToItsRecipientWithoutItsBody() throws Exception {
        String body = "Bonjour, est-ce que la voiture est toujours disponible ? Je peux passer samedi matin à Sfax.";
        String conversation = start(buyer, body);

        List<ConsumerRecord<String, String>> events = eventsOf(seller, 1);
        String event = events.getFirst().value();
        assertThat((String) JsonPath.read(event, "$.type")).isEqualTo(MessageEvents.MESSAGE_SENT);
        assertThat((Integer) JsonPath.read(event, "$.schemaVersion")).isEqualTo(1);
        assertThat((String) JsonPath.read(event, "$.userId")).isEqualTo(seller.toString());
        assertThat((String) JsonPath.read(event, "$.data.conversationId")).isEqualTo(conversation);
        assertThat((String) JsonPath.read(event, "$.data.listingId")).isEqualTo(listing.toString());
        assertThat((String) JsonPath.read(event, "$.data.listingTitle")).isEqualTo("Peugeot 208 diesel");
        assertThat((String) JsonPath.read(event, "$.data.senderId")).isEqualTo(buyer.toString());
        assertThat((Boolean) JsonPath.read(event, "$.data.recipientOnline")).isFalse();
        String preview = JsonPath.read(event, "$.data.preview");
        assertThat(preview).hasSize(60).endsWith("…").startsWith("Bonjour, est-ce que la voiture");
        assertThat(event).doesNotContain("samedi");
        // Nothing for the sender: their first message reads nothing
        assertThat(eventsOf(buyer, 0)).isEmpty();
    }

    @Test
    void readingAConversationIsAnnouncedOnceForTheReader() throws Exception {
        String conversation = start(buyer, "Bonjour");
        long sequence = ((Number) JsonPath.read(eventsOf(seller, 1).getFirst().value(), "$.data.sequence")).longValue();

        read(seller, conversation);
        read(seller, conversation);

        List<ConsumerRecord<String, String>> events = eventsOf(seller, 2);
        assertThat(events).hasSize(2);
        String event = events.get(1).value();
        assertThat((String) JsonPath.read(event, "$.type")).isEqualTo(MessageEvents.CONVERSATION_READ);
        assertThat((String) JsonPath.read(event, "$.data.conversationId")).isEqualTo(conversation);
        assertThat(((Number) JsonPath.read(event, "$.data.readUpTo")).longValue()).isEqualTo(sequence);
    }

    @Test
    void answeringAnUnreadConversationAlsoReadsIt() throws Exception {
        String conversation = start(buyer, "Bonjour");

        mockMvc.perform(post("/conversations/{id}/messages", conversation)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller))
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Oui\"}"))
                .andExpect(status().isCreated());

        List<String> types = eventsOf(seller, 2).stream()
                .map(record -> (String) JsonPath.read(record.value(), "$.type")).toList();
        assertThat(types).containsExactly(MessageEvents.MESSAGE_SENT, MessageEvents.CONVERSATION_READ);
        String toBuyer = eventsOf(buyer, 1).getFirst().value();
        assertThat((String) JsonPath.read(toBuyer, "$.type")).isEqualTo(MessageEvents.MESSAGE_SENT);
        assertThat((String) JsonPath.read(toBuyer, "$.data.preview")).isEqualTo("Oui");
    }

    @Test
    void aRefusedMessageWritesNoEvent() throws Exception {
        mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listing + "\",\"body\":\"Bonjour\"}"))
                .andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox_events WHERE aggregate_id IN (?, ?)",
                Integer.class, buyer, seller)).isZero();
    }

    private String start(UUID from, String body) throws Exception {
        String response = mockMvc.perform(post("/conversations")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(from))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listing + "\",\"body\":\"" + body + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(response, "$.conversation.id");
    }

    private void read(UUID reader, String conversation) throws Exception {
        mockMvc.perform(post("/conversations/{id}/read", conversation)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(reader)))
                .andExpect(status().isNoContent());
    }

    /** The events keyed by {@code userId}, once there are {@code count} (or after a short wait for none). */
    private static List<ConsumerRecord<String, String>> eventsOf(UUID userId, int count) {
        return TestRedpanda.read(MessageEvents.TOPIC, record -> userId.toString().equals(record.key()),
                records -> count > 0 && records.size() >= count, Duration.ofSeconds(count == 0 ? 2 : 20));
    }
}
