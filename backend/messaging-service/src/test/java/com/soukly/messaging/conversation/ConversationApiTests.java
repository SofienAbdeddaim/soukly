package com.soukly.messaging.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestJwks;
import com.soukly.messaging.support.TestServices;

/** A buyer writes to the seller of a listing, they answer each other, each one reads their inbox (CHAT-01). */
class ConversationApiTests extends IntegrationTest {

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
    void aBuyerStartsAConversationWithTheSellerOfAListing() throws Exception {
        start(buyer, listing, "Bonjour, est-ce toujours disponible ?")
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.created").value(true))
                .andExpect(jsonPath("$.conversation.role").value("BUYER"))
                .andExpect(jsonPath("$.conversation.listing.id").value(listing.toString()))
                .andExpect(jsonPath("$.conversation.listing.title").value("Peugeot 208 diesel"))
                .andExpect(jsonPath("$.conversation.listing.price").value(32000))
                .andExpect(jsonPath("$.conversation.listing.currency").value("TND"))
                .andExpect(jsonPath("$.conversation.listing.thumbnailUrl").isString())
                .andExpect(jsonPath("$.conversation.counterpart.displayName").value("Mohamed B."))
                .andExpect(jsonPath("$.conversation.counterpart.photoUrl").isEmpty())
                .andExpect(jsonPath("$.conversation.lastMessage.preview").value("Bonjour, est-ce toujours disponible ?"))
                .andExpect(jsonPath("$.conversation.lastMessage.sentByMe").value(true))
                .andExpect(jsonPath("$.conversation.unreadCount").value(0))
                .andExpect(jsonPath("$.message.body").value("Bonjour, est-ce toujours disponible ?"))
                .andExpect(jsonPath("$.message.sentByMe").value(true))
                .andExpect(jsonPath("$.message.read").value(false));
    }

    @Test
    void theLogoOfAProShopShowsBesideItsName() throws Exception {
        UUID pro = TestServices.pro("Auto Sfax", "https://photos.example.test/pros/logo-1.webp");
        UUID proListing = TestServices.onlineListing(pro);
        String conversation = id(start(buyer, proListing, "Bonjour").andExpect(status().isCreated())
                .andExpect(jsonPath("$.conversation.counterpart.displayName").value("Auto Sfax"))
                .andExpect(jsonPath("$.conversation.counterpart.photoUrl")
                        .value("https://photos.example.test/pros/logo-1.webp")));

        inbox(pro, "selling")
                .andExpect(jsonPath("$.items[0].id").value(conversation))
                .andExpect(jsonPath("$.items[0].counterpart.displayName").value("Karim B."))
                .andExpect(jsonPath("$.items[0].counterpart.photoUrl").isEmpty());
    }

    @Test
    void writingAgainAboutTheSameListingJoinsTheSameConversation() throws Exception {
        String first = id(start(buyer, listing, "Bonjour").andExpect(status().isCreated()));

        String second = id(start(buyer, listing, "Vous êtes là ?").andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false)));

        assertThat(second).isEqualTo(first);
        messages(buyer, first).andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].body").value("Bonjour"))
                .andExpect(jsonPath("$.items[1].body").value("Vous êtes là ?"));
    }

    @Test
    void aSellerCannotWriteAboutTheirOwnListing() throws Exception {
        start(seller, listing, "Bonjour")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:own-listing"));
    }

    @Test
    void aListingThatIsNotOnlineOrUnknownCannotBeContacted() throws Exception {
        UUID expired = TestServices.listing(seller, "EXPIRED", false);

        start(buyer, expired, "Bonjour")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:listing-not-online"));
        start(buyer, UUID.randomUUID(), "Bonjour")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:listing-not-found"));
    }

    @Test
    void listingServiceDownIsAnsweredServiceUnavailable() throws Exception {
        TestServices.listingsDown(true);

        start(buyer, listing, "Bonjour").andExpect(status().isServiceUnavailable());
    }

    @Test
    void anEmptyOrTooLongMessageIsRefused() throws Exception {
        start(buyer, listing, " \n\t ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("body"))
                .andExpect(jsonPath("$.errors[0].code").value("body.required"));
        start(buyer, listing, "a".repeat(2001))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("body.too-long"));
        mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(buyer))
                .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Bonjour\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("listingId.required"));
    }

    @Test
    void theSellerAnswersAndEachSideSeesWhatTheyHaveNotRead() throws Exception {
        String conversation = id(start(buyer, listing, "Bonjour, est-ce toujours disponible ?"));

        inbox(seller, "selling")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(conversation))
                .andExpect(jsonPath("$.items[0].role").value("SELLER"))
                .andExpect(jsonPath("$.items[0].counterpart.displayName").value("Karim B."))
                .andExpect(jsonPath("$.items[0].unreadCount").value(1))
                .andExpect(jsonPath("$.items[0].lastMessage.sentByMe").value(false));
        unreadCount(seller).andExpect(jsonPath("$.conversations").value(1));
        inbox(seller, "buying").andExpect(jsonPath("$.items.length()").value(0));

        send(seller, conversation, "Oui, toujours disponible.").andExpect(status().isCreated())
                .andExpect(jsonPath("$.sentByMe").value(true));

        // Answering reads the conversation
        unreadCount(seller).andExpect(jsonPath("$.conversations").value(0));
        unreadCount(buyer).andExpect(jsonPath("$.conversations").value(1));
        inbox(buyer, "buying")
                .andExpect(jsonPath("$.items[0].unreadCount").value(1))
                .andExpect(jsonPath("$.items[0].lastMessage.preview").value("Oui, toujours disponible."));
        // The buyer's first message was read by the seller
        messages(buyer, conversation)
                .andExpect(jsonPath("$.items[0].sentByMe").value(true))
                .andExpect(jsonPath("$.items[0].read").value(true))
                .andExpect(jsonPath("$.items[1].sentByMe").value(false));

        mockMvc.perform(post("/conversations/" + conversation + "/read").header(HttpHeaders.AUTHORIZATION,
                bearer(buyer))).andExpect(status().isNoContent());

        unreadCount(buyer).andExpect(jsonPath("$.conversations").value(0));
        messages(seller, conversation).andExpect(jsonPath("$.items[1].read").value(true));
    }

    @Test
    void theInboxShowsTheMostRecentActivityFirstPageByPage() throws Exception {
        UUID other = TestServices.onlineListing(TestServices.member("Amel T."));
        UUID third = TestServices.onlineListing(TestServices.member("Sana K."));
        String first = id(start(buyer, listing, "Un"));
        String second = id(start(buyer, other, "Deux"));
        String last = id(start(buyer, third, "Trois"));
        send(buyer, first, "Encore un").andExpect(status().isCreated());

        String cursor = JsonPath.read(inbox(buyer, "all", "limit=2")
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first))
                .andExpect(jsonPath("$.items[1].id").value(last))
                .andReturn().getResponse().getContentAsString(), "$.nextCursor");
        inbox(buyer, "all", "limit=2&cursor=" + cursor)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(second))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void messagesComeOldestFirstWithACursorForTheOlderOnes() throws Exception {
        String conversation = id(start(buyer, listing, "1"));
        for (int i = 2; i <= 5; i++) {
            send(i % 2 == 0 ? seller : buyer, conversation, Integer.toString(i)).andExpect(status().isCreated());
        }

        String cursor = JsonPath.read(mockMvc.perform(get("/conversations/" + conversation + "/messages?limit=3")
                .header(HttpHeaders.AUTHORIZATION, bearer(buyer)))
                .andExpect(jsonPath("$.items[0].body").value("3"))
                .andExpect(jsonPath("$.items[2].body").value("5"))
                .andReturn().getResponse().getContentAsString(), "$.nextCursor");
        mockMvc.perform(get("/conversations/" + conversation + "/messages?limit=3&cursor=" + cursor)
                .header(HttpHeaders.AUTHORIZATION, bearer(buyer)))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].body").value("1"))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    @Test
    void someoneOutsideTheConversationCannotReadOrWriteIt() throws Exception {
        String conversation = id(start(buyer, listing, "Bonjour"));
        UUID stranger = TestServices.member("Youssef M.");

        mockMvc.perform(get("/conversations/" + conversation).header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:conversation-not-found"));
        messages(stranger, conversation).andExpect(status().isNotFound());
        send(stranger, conversation, "Coucou").andExpect(status().isNotFound());
        mockMvc.perform(get("/conversations/not-an-id").header(HttpHeaders.AUTHORIZATION, bearer(stranger)))
                .andExpect(status().isNotFound());
    }

    @Test
    void theNameOfAClosedAccountIsUnknown() throws Exception {
        UUID closed = UUID.randomUUID();
        String conversation = id(start(closed, listing, "Bonjour"));

        mockMvc.perform(get("/conversations/" + conversation).header(HttpHeaders.AUTHORIZATION, bearer(seller)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.counterpart.displayName").isEmpty())
                .andExpect(jsonPath("$.unreadCount").value(1));
    }

    @Test
    void lineBreaksAreKeptAndControlCharactersRemoved() throws Exception {
        start(buyer, listing, "  Bonjour\r\n\r\n\r\n\r\nSamedi ?\u0007  ")
                .andExpect(jsonPath("$.message.body").value("Bonjour\n\nSamedi ?"))
                .andExpect(jsonPath("$.conversation.lastMessage.preview").value("Bonjour Samedi ?"));
    }

    @Test
    void everyEndpointNeedsAnAccessToken() throws Exception {
        mockMvc.perform(get("/conversations")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/conversations/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/conversations").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void anUnknownBoxIsRefused() throws Exception {
        inbox(buyer, "trash").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("box.invalid"));
    }

    private ResultActions start(UUID user, UUID listingId, String body) throws Exception {
        return mockMvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingId\":\"" + listingId + "\",\"body\":" + json(body) + "}"));
    }

    private ResultActions send(UUID user, String conversation, String body) throws Exception {
        return mockMvc.perform(post("/conversations/" + conversation + "/messages")
                .header(HttpHeaders.AUTHORIZATION, bearer(user)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":" + json(body) + "}"));
    }

    private ResultActions inbox(UUID user, String box) throws Exception {
        return inbox(user, box, "");
    }

    private ResultActions inbox(UUID user, String box, String query) throws Exception {
        return mockMvc.perform(get("/conversations?box=" + box + (query.isEmpty() ? "" : "&" + query))
                .header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    private ResultActions messages(UUID user, String conversation) throws Exception {
        return mockMvc.perform(get("/conversations/" + conversation + "/messages")
                .header(HttpHeaders.AUTHORIZATION, bearer(user)));
    }

    private ResultActions unreadCount(UUID user) throws Exception {
        return mockMvc.perform(get("/conversations/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(user)))
                .andExpect(status().isOk());
    }

    private static String id(ResultActions started) throws Exception {
        return JsonPath.read(started.andReturn().getResponse().getContentAsString(), "$.conversation.id");
    }

    private static String bearer(UUID user) {
        return "Bearer " + TestJwks.token(user);
    }

    private static String json(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
