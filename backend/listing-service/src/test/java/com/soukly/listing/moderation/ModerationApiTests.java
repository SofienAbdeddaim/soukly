package com.soukly.listing.moderation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.soukly.listing.support.IntegrationTest;
import com.soukly.listing.support.TestJwks;
import com.soukly.listing.support.TestListings;
import com.soukly.listing.support.TestUserService;

/**
 * Reports and moderation of ADM-01: one report per member and listing, the limit per member, the automatic hide
 * after scam reports, and the decisions of the owners with their effects on the page, the search and "My listings".
 */
class ModerationApiTests extends IntegrationTest {

    private static final UUID MODERATOR = UUID.randomUUID();
    private static final String OWNER_TOKEN = "Bearer " + TestJwks.sign(TestJwks.claims(MODERATOR)
            .claim("roles", List.of("USER", "OWNER")).build());

    @Autowired
    private ModerationService moderation;

    private UUID seller;
    private UUID member;

    @BeforeEach
    void newAccounts() {
        seller = UUID.randomUUID();
        member = UUID.randomUUID();
    }

    @Test
    void aReportIsRecordedOncePerMemberAndAppearsInTheQueue() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);

        report(member, id, "{ \"reason\": \"SCAM\", \"comment\": \"  Asks for a transfer first  \" }")
                .andExpect(status().isNoContent());
        // The last report wins
        report(member, id, "{ \"reason\": \"DUPLICATE\" }").andExpect(status().isNoContent());

        assertThat(jdbc.queryForList("SELECT reason FROM listing_reports WHERE listing_id = ?", String.class, id))
                .containsExactly("DUPLICATE");
        String queue = body(mockMvc.perform(get("/listings/admin/reports").header(HttpHeaders.AUTHORIZATION,
                OWNER_TOKEN)));
        String item = "$.items[?(@.listingId == '" + id + "')]";
        assertThat(JsonPath.<List<Object>>read(queue, item + ".reporters")).containsExactly(1);
        assertThat(JsonPath.<List<Object>>read(queue, item + ".reasons.DUPLICATE")).containsExactly(1);
        assertThat(JsonPath.<List<Object>>read(queue, item + ".title")).containsExactly("Canapé d'angle en cuir");
        assertThat(JsonPath.<List<Object>>read(queue, item + ".seller.displayName"))
                .containsExactly(TestUserService.DISPLAY_NAME);
        assertThat(JsonPath.<Integer>read(queue, "$.openCount")).isPositive();
        // Who reported is never in the answers
        assertThat(queue).doesNotContain(member.toString());
        String detail = body(mockMvc.perform(get("/listings/admin/reports/" + id)
                .header(HttpHeaders.AUTHORIZATION, OWNER_TOKEN)));
        assertThat(detail).doesNotContain(member.toString());
        assertThat(JsonPath.<List<String>>read(detail, "$.reports[*].reason")).containsExactly("DUPLICATE");
    }

    @Test
    void theCommentIsTrimmedAndCheckedAndTheReasonIsRequired() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);

        report(member, id, "{ \"comment\": \"no reason\" }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("reason"));
        report(member, id, "{ \"reason\": \"SPAM\" }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("invalid"));
        report(member, id, "{ \"reason\": \"OTHER\", \"comment\": \"" + "x".repeat(501) + "\" }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("comment"));
        report(member, id, "{ \"reason\": \"OTHER\", \"comment\": \"  Looks fake  \" }")
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT comment FROM listing_reports WHERE listing_id = ?", String.class, id))
                .isEqualTo("Looks fake");
    }

    @Test
    void aVisitorTheSellerAndAListingThatIsNotOnlineCannotBeReported() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        UUID draft = TestListings.completeDraft(mockMvc, jdbc, seller, 1);

        mockMvc.perform(post("/listings/" + id + "/reports").contentType(MediaType.APPLICATION_JSON)
                .content("{ \"reason\": \"SCAM\" }"))
                .andExpect(status().isUnauthorized());
        report(seller, id, "{ \"reason\": \"SCAM\" }")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:own-listing"));
        report(member, draft, "{ \"reason\": \"SCAM\" }").andExpect(status().isNotFound());
        report(member, UUID.randomUUID(), "{ \"reason\": \"SCAM\" }").andExpect(status().isNotFound());
        mockMvc.perform(post("/listings/" + id + "/deactivate")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller)))
                .andExpect(status().isOk());
        report(member, id, "{ \"reason\": \"SCAM\" }").andExpect(status().isGone());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_reports WHERE listing_id IN (?, ?)",
                Long.class, id, draft)).isZero();
    }

    @Test
    void after20ReportsIn24HoursTheMemberWaits() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        UUID earlier = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_CAR, 1);
        Instant now = clock.instant();
        report(member, earlier, "{ \"reason\": \"SOLD\" }").andExpect(status().isNoContent());
        // 19 other reports 23 hours ago
        for (int i = 0; i < 19; i++) {
            UUID listing = TestListings.draft(mockMvc, UUID.randomUUID(), "{ \"categoryCode\": \"home.furniture\" }");
            jdbc.update("""
                    INSERT INTO listing_reports (listing_id, reporter_id, reason, status, created_at)
                    VALUES (?, ?, 'OTHER', 'OPEN', ?)""", listing, member,
                    Timestamp.from(now.minus(Duration.ofHours(23))));
        }

        report(member, id, "{ \"reason\": \"SCAM\" }")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "3601"))
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:report-limit-reached"));
        // Reporting the same listing again replaces the report: it does not count
        report(member, earlier, "{ \"reason\": \"SCAM\" }").andExpect(status().isNoContent());

        clock.advance(Duration.ofHours(1).plusSeconds(1));
        report(member, id, "{ \"reason\": \"SCAM\" }").andExpect(status().isNoContent());
    }

    @Test
    void threeScamReportsSentInParallelHideTheListingFromTheSearchButNotItsPage() throws Exception {
        String title = "Moderation " + UUID.randomUUID().toString().substring(0, 8);
        UUID id = TestListings.published(mockMvc, jdbc, seller,
                TestListings.COMPLETE_FURNITURE.replace("Canapé d'angle en cuir", title), 1);
        report(UUID.randomUUID(), id, "{ \"reason\": \"OTHER\" }").andExpect(status().isNoContent());
        assertThat(searchIds(title)).containsExactly(id.toString());

        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                UUID reporter = UUID.randomUUID();
                Callable<Integer> call = () -> report(reporter, id, "{ \"reason\": \"SCAM\" }")
                        .andReturn().getResponse().getStatus();
                results.add(pool.submit(call));
            }
            for (Future<Integer> result : results) {
                assertThat(result.get()).isEqualTo(204);
            }
        } finally {
            pool.shutdown();
        }

        assertThat(jdbc.queryForObject("SELECT hidden_until_review FROM listing_moderation WHERE listing_id = ?",
                Boolean.class, id)).isTrue();
        assertThat(searchIds(title)).isEmpty();
        mockMvc.perform(get("/listings/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.underReview").value(true));

        // Kept: back in the search, the reports dismissed
        decide("keep", id, null).andExpect(status().isOk()).andExpect(jsonPath("$.item.reporters").value(0));
        assertThat(searchIds(title)).containsExactly(id.toString());
        mockMvc.perform(get("/listings/" + id)).andExpect(jsonPath("$.underReview").value(false));
        assertThat(jdbc.queryForList("SELECT DISTINCT status FROM listing_reports WHERE listing_id = ?",
                String.class, id)).containsExactly("DISMISSED");
    }

    @Test
    void twoScamReportsOrOldOnesDoNotHideTheListing() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        jdbc.update("""
                INSERT INTO listing_reports (listing_id, reporter_id, reason, status, created_at)
                VALUES (?, ?, 'SCAM', 'OPEN', ?)""", id, UUID.randomUUID(),
                Timestamp.from(clock.instant().minus(Duration.ofHours(25))));
        report(UUID.randomUUID(), id, "{ \"reason\": \"SCAM\" }").andExpect(status().isNoContent());
        report(UUID.randomUUID(), id, "{ \"reason\": \"SCAM\" }").andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_moderation WHERE listing_id = ?", Long.class,
                id)).isZero();
    }

    @Test
    void aRemovedListingIsGoneLockedForItsSellerAndRestoredByMistake() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        report(member, id, "{ \"reason\": \"FORBIDDEN\" }").andExpect(status().isNoContent());

        decide("remove", id, "{ \"reason\": \"FORBIDDEN\", \"note\": \"Weapons are not allowed.\" }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.item.status").value("INACTIVE"))
                .andExpect(jsonPath("$.removal.reason").value("FORBIDDEN"))
                .andExpect(jsonPath("$.actions[0].action").value("REMOVE"))
                .andExpect(jsonPath("$.actions[0].note").value("Weapons are not allowed."));

        mockMvc.perform(get("/listings/" + id)).andExpect(status().isGone());
        assertThat(jdbc.queryForList("SELECT DISTINCT status FROM listing_reports WHERE listing_id = ?",
                String.class, id)).containsExactly("ACTIONED");
        assertThat(events(id)).containsExactly("listing.published", "listing.deactivated", "listing.removed");
        String removed = jdbc.queryForObject(
                "SELECT payload::text FROM outbox_events WHERE aggregate_id = ? AND type = 'listing.removed'",
                String.class, id);
        assertThat(JsonPath.<String>read(removed, "$.data.reason")).isEqualTo("FORBIDDEN");
        assertThat(JsonPath.<String>read(removed, "$.data.note")).isEqualTo("Weapons are not allowed.");
        assertThat(JsonPath.<String>read(removed, "$.data.title")).isEqualTo("Canapé d'angle en cuir");
        assertThat(removed).doesNotContain(member.toString());

        // "My listings": deactivated tab, with the reason
        mockMvc.perform(get("/listings/mine?status=INACTIVE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller)))
                .andExpect(jsonPath("$.items[0].id").value(id.toString()))
                .andExpect(jsonPath("$.items[0].removedBySoukly.reason").value("FORBIDDEN"))
                .andExpect(jsonPath("$.items[0].removedBySoukly.note").value("Weapons are not allowed."));
        // The seller can neither renew nor edit it
        mockMvc.perform(post("/listings/" + id + "/renew")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:listing-removed"));
        mockMvc.perform(patch("/listings/" + id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(seller))
                .header(HttpHeaders.IF_MATCH, "\"3\"")
                .contentType("application/merge-patch+json")
                .content("{ \"title\": \"Same sofa\" }"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:listing-removed"));
        decide("remove", id, "{ \"reason\": \"SCAM\" }")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("listing.removed-already"));

        String list = body(mockMvc.perform(get("/listings/admin/reports?status=removed")
                .header(HttpHeaders.AUTHORIZATION, OWNER_TOKEN)));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].listingId")).contains(id.toString());

        decide("restore", id, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.item.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.removal").isEmpty())
                .andExpect(jsonPath("$.actions[0].action").value("RESTORE"));
        mockMvc.perform(get("/listings/" + id)).andExpect(status().isOk());
        assertThat(events(id)).endsWith("listing.removed", "listing.renewed");
        decide("restore", id, null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("listing.not-removed"));
    }

    @Test
    void aRemovedListingPastItsExpiryIsRestoredExpired() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        decide("remove", id, "{ \"reason\": \"DUPLICATE\" }").andExpect(status().isOk());
        clock.advance(Duration.ofDays(61));

        decide("restore", id, null).andExpect(status().isOk()).andExpect(jsonPath("$.item.status").value("EXPIRED"));
    }

    @Test
    void onlyTheOwnersOfSouklyModerate() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        String memberToken = "Bearer " + TestJwks.token(member);

        mockMvc.perform(get("/listings/admin/reports").header(HttpHeaders.AUTHORIZATION, memberToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/listings/admin/reports")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/listings/admin/listings/" + id + "/remove")
                .header(HttpHeaders.AUTHORIZATION, memberToken)
                .contentType(MediaType.APPLICATION_JSON).content("{ \"reason\": \"SCAM\" }"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/listings/" + id)).andExpect(status().isOk());
    }

    @Test
    void aDeletedAccountsReportsAreErased() throws Exception {
        UUID id = TestListings.published(mockMvc, jdbc, seller, TestListings.COMPLETE_FURNITURE, 1);
        report(member, id, "{ \"reason\": \"SOLD\" }").andExpect(status().isNoContent());

        assertThat(moderation.forgetReporter(member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM listing_reports WHERE reporter_id = ?", Long.class,
                member)).isZero();
    }

    private ResultActions report(UUID user, UUID id, String body) throws Exception {
        return mockMvc.perform(post("/listings/" + id + "/reports")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwks.token(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private ResultActions decide(String action, UUID id, String body) throws Exception {
        var request = post("/listings/admin/listings/" + id + "/" + action)
                .header(HttpHeaders.AUTHORIZATION, OWNER_TOKEN);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private List<String> searchIds(String title) throws Exception {
        String page = body(mockMvc.perform(get("/listings").param("q", title)));
        return JsonPath.read(page, "$.items[*].id");
    }

    private List<String> events(UUID id) {
        return jdbc.queryForList("SELECT type FROM outbox_events WHERE aggregate_id = ? ORDER BY sequence",
                String.class, id);
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
