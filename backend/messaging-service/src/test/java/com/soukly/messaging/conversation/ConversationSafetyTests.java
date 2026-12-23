package com.soukly.messaging.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.soukly.messaging.support.Conversations;
import com.soukly.messaging.support.IntegrationTest;
import com.soukly.messaging.support.TestServices;

/** Archive, block and report a conversation (CHAT-05). */
class ConversationSafetyTests extends IntegrationTest {

    private Conversations api;
    private UUID buyer;
    private UUID seller;
    private UUID listing;

    @BeforeEach
    void members() {
        api = new Conversations(mockMvc);
        buyer = TestServices.member("Karim B.");
        seller = TestServices.member("Mohamed B.");
        listing = TestServices.onlineListing(seller);
    }

    @Test
    void anArchivedConversationLeavesTheInboxUntilANewMessageComes() throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour");

        api.toggle(seller, conversation, "archive", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(true));
        api.inbox(seller, "all").andExpect(jsonPath("$.items.length()").value(0));
        api.inbox(seller, "selling").andExpect(jsonPath("$.items.length()").value(0));
        api.inbox(seller, "archived").andExpect(jsonPath("$.items[0].id").value(conversation))
                .andExpect(jsonPath("$.items[0].archived").value(true));
        api.unreadCount(seller).andExpect(jsonPath("$.conversations").value(0));
        // Only for the one who archived it
        api.inbox(buyer, "all").andExpect(jsonPath("$.items[0].id").value(conversation));

        api.send(buyer, conversation, "Vous etes la ?").andExpect(status().isCreated());

        api.inbox(seller, "all").andExpect(jsonPath("$.items[0].id").value(conversation))
                .andExpect(jsonPath("$.items[0].archived").value(false));
        api.inbox(seller, "archived").andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void anArchivedConversationComesBackByHand() throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour");
        api.toggle(buyer, conversation, "archive", true).andExpect(status().isOk());

        api.toggle(buyer, conversation, "archive", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(false));
        api.inbox(buyer, "buying").andExpect(jsonPath("$.items[0].id").value(conversation));
    }

    @Test
    void aBlockStopsTheMessagesBothWaysUntilItIsLifted() throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour");

        api.toggle(seller, conversation, "block", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value("blocked"))
                .andExpect(jsonPath("$.blockedByMe").value(true));
        api.find(buyer, conversation).andExpect(jsonPath("$.closed").value("blocked"))
                .andExpect(jsonPath("$.blockedByMe").value(false));
        api.send(buyer, conversation, "Allo ?").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:blocked"));
        api.send(seller, conversation, "Non").andExpect(status().isConflict());
        // Writing again from the listing, or about another listing of the same seller, is refused too
        api.start(buyer, listing, "Encore moi").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:blocked"));
        api.start(buyer, TestServices.onlineListing(seller), "Et celle-ci ?").andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:blocked"));
        // The messages stay readable
        api.find(buyer, conversation).andExpect(status().isOk());

        api.toggle(seller, conversation, "block", false).andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").doesNotExist());
        api.send(buyer, conversation, "Merci").andExpect(status().isCreated());
    }

    @Test
    void aReportIsRecordedOnceAndCanBlockTheMember() throws Exception {
        String conversation = api.started(buyer, listing, "Envoyez un acompte par mandat");

        api.report(seller, conversation, "{\"reason\":\"spam\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").doesNotExist());
        api.report(seller, conversation, "{\"reason\":\"SCAM\",\"block\":true}").andExpect(status().isOk())
                .andExpect(jsonPath("$.closed").value("blocked"))
                .andExpect(jsonPath("$.blockedByMe").value(true));

        assertThat(jdbc.queryForList("SELECT reason FROM reports WHERE conversation_id = ?::uuid", String.class,
                conversation)).containsExactly("SCAM");
        assertThat(jdbc.queryForObject("SELECT reported_id FROM reports WHERE conversation_id = ?::uuid", UUID.class,
                conversation)).isEqualTo(buyer);
    }

    @Test
    void aReportNeedsAKnownReasonAndAMember() throws Exception {
        String conversation = api.started(buyer, listing, "Bonjour");

        api.report(seller, conversation, "{\"reason\":\"rude\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("reason.invalid"));
        api.report(seller, conversation, "{}").andExpect(status().isBadRequest());
        api.report(TestServices.member("Sana K."), conversation, "{\"reason\":\"SPAM\"}")
                .andExpect(status().isNotFound());
        api.toggle(TestServices.member("Sana K."), conversation, "block", true).andExpect(status().isNotFound());
    }
}
