package com.soukly.messaging.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.soukly.common.event.ListingEvents;
import com.soukly.common.event.UserEvents;
import com.soukly.messaging.conversation.ConversationLifecycle;
import com.soukly.messaging.support.Conversations;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestRedpanda;
import com.soukly.messaging.support.TestServices;

/**
 * The listing and user events close, open and refresh the conversations; the purge erases the old ones (CHAT-05).
 */
class LifecycleEventTests extends IntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Autowired
    private ConversationLifecycle lifecycle;

    private Conversations api;
    private UUID buyer;
    private UUID seller;
    private UUID listing;
    private String conversation;

    @BeforeEach
    void conversation() throws Exception {
        api = new Conversations(mockMvc);
        buyer = TestServices.member("Karim B.");
        seller = TestServices.member("Mohamed B.");
        listing = TestServices.onlineListing(seller);
        conversation = api.started(buyer, listing, "Bonjour");
    }

    @Test
    void anExpiredListingClosesTheConversationAndARenewalOpensIt() throws Exception {
        TestServices.listing(listing, seller, "EXPIRED", false, "Peugeot 208 diesel");
        publishListingEvent(ListingEvents.EXPIRED);

        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.closed").value("listing-removed"))
                .andExpect(jsonPath("$.listing.status").value("EXPIRED")));
        api.send(seller, conversation, "Toujours la").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:conversation-closed"));
        api.start(buyer, listing, "Encore ?").andExpect(status().isConflict());

        TestServices.listing(listing, seller, "PUBLISHED", true, "Peugeot 208 diesel");
        publishListingEvent(ListingEvents.RENEWED);

        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.closed").doesNotExist()));
        api.send(seller, conversation, "De nouveau en ligne").andExpect(status().isCreated());
    }

    @Test
    void aChangedListingIsCopiedAgainOnce() throws Exception {
        TestServices.listing(listing, seller, "PUBLISHED", true, "Peugeot 208 diesel, prix en baisse");
        String eventId = publishListingEvent(ListingEvents.UPDATED);

        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.listing.title").value("Peugeot 208 diesel, prix en baisse")));

        // The same event again changes nothing, even if listing-service now says otherwise
        TestServices.listing(listing, seller, "PUBLISHED", true, "Autre titre");
        lifecycle.listingChanged(UUID.fromString(eventId), listing);
        api.find(buyer, conversation).andExpect(jsonPath("$.listing.title").value("Peugeot 208 diesel, prix en baisse"));
    }

    @Test
    void aListingErasedFromListingServiceStaysReadableAndClosed() throws Exception {
        TestServices.forgetListing(listing);
        publishListingEvent(ListingEvents.DELETED);

        await().atMost(WAIT).untilAsserted(() -> api.find(buyer, conversation)
                .andExpect(jsonPath("$.closed").value("listing-removed"))
                .andExpect(jsonPath("$.listing.status").value("DELETED"))
                .andExpect(jsonPath("$.listing.title").value("Peugeot 208 diesel"))
                .andExpect(jsonPath("$.listing.thumbnailUrl").doesNotExist()));
    }

    @Test
    void aDeletedAccountClosesItsConversationsThenThePurgeErasesThem() throws Exception {
        Instant deletedAt = clock.instant();
        TestRedpanda.send(UserEvents.TOPIC, buyer.toString(), """
                {"eventId":"%s","type":"user.deleted","schemaVersion":1,"occurredAt":"%s","userId":"%s","data":{}}
                """.formatted(UUID.randomUUID(), deletedAt, buyer));

        await().atMost(WAIT).untilAsserted(() -> api.find(seller, conversation)
                .andExpect(jsonPath("$.closed").value("account-deleted")));
        api.send(seller, conversation, "Vous etes la ?").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:conversation-closed"));

        lifecycle.purge(deletedAt.minus(Duration.ofDays(365)), deletedAt.minus(Duration.ofDays(30)),
                deletedAt.minus(Duration.ofDays(30)));
        api.find(seller, conversation).andExpect(status().isOk());

        lifecycle.purge(deletedAt.minus(Duration.ofDays(365)), deletedAt.plusSeconds(1),
                deletedAt.minus(Duration.ofDays(30)));
        api.find(seller, conversation).andExpect(status().isNotFound());
    }

    @Test
    void conversationsWithoutAMessageFor12MonthsAreErased() throws Exception {
        UUID other = TestServices.onlineListing(seller);
        String recent = api.started(buyer, other, "Et celle-ci ?");
        jdbc.update("UPDATE conversations SET last_message_at = last_message_at - interval '366 days'"
                + " WHERE id = ?::uuid", conversation);

        lifecycle.purge(clock.instant().minus(Duration.ofDays(365)), clock.instant().minus(Duration.ofDays(30)),
                clock.instant().minus(Duration.ofDays(30)));

        api.find(buyer, conversation).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE conversation_id = ?::uuid", Integer.class,
                conversation)).isZero();
        api.find(buyer, recent).andExpect(status().isOk());
    }

    private String publishListingEvent(String type) {
        return publishListingEventFor(listing, type);
    }

    private String publishListingEventFor(UUID listingId, String type) {
        String eventId = UUID.randomUUID().toString();
        TestRedpanda.send(ListingEvents.TOPIC, listingId.toString(), listingEvent(eventId, type, listingId));
        return eventId;
    }

    private String listingEvent(String eventId, String type, UUID listingId) {
        return """
                {"eventId":"%s","type":"%s","schemaVersion":1,"occurredAt":"%s","listingId":"%s","ownerId":"%s",
                 "data":{}}
                """.formatted(eventId, type, Instant.now(), listingId, seller);
    }
}
