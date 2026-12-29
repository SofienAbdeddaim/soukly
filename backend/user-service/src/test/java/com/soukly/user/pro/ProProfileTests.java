package com.soukly.user.pro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import com.soukly.user.phone.OtpChannel;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;
import com.soukly.user.support.TestSmtpServer;

import jakarta.mail.internet.MimeMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * PRO-01: pro form, the owners' review of new profiles, shop page, badge request and the decisions of the owners,
 * invite links.
 */
class ProProfileTests extends IntegrationTest {

    private static final String PASSWORD = "Jasmin-Carthage-2026";
    private static final String PRO_EMAIL = "contact@autosfax.tn";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String FORM = """
            {"businessName": "  Auto   Sfax ", "businessType": "CAR_DEALER", "governorateCode": "sfax",
             "delegationCode": "sfax.sfax-ville", "description": "Voitures d'occasion contrôlées.",
             "openingHours": "Lun-sam 9 h-19 h", "websiteUrl": "autosfax.tn",
             "facebookUrl": "https://www.facebook.com/autosfax", "registrationNumber": "1234567/a"}""";

    @MockitoBean
    private ListingCounts listingCounts;

    private UUID proId;

    @BeforeEach
    void accounts() {
        proId = createAccount(PRO_EMAIL, PASSWORD, "ACTIVE");
        createAccount(OWNER_EMAIL, PASSWORD, "ACTIVE");
        when(listingCounts.published(any())).thenReturn(OptionalLong.of(1));
        // No channel for one-time codes: the badge does not ask for a verified number (see the VER-01 test below)
        otp.onlyChannels();
        whatsappLink.off();
    }

    @Test
    void onceCodesCanBeSentTheBadgeNeedsAVerifiedNumber() throws Exception {
        otp.onlyChannels(OtpChannel.WHATSAPP);
        String pro = bearer(PRO_EMAIL);
        openShop(pro, FORM);

        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(jsonPath("$.checks.phoneVerified").value(false));
        badgeRequest(pro).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone-verification-required"));

        jdbc.update("UPDATE users SET phone_verified_e164 = phone_e164, phone_verified_at = now() WHERE id = ?", proId);
        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(jsonPath("$.checks.phoneVerified").value(true));
        badgeRequest(pro).andExpect(status().isOk()).andExpect(jsonPath("$.badgeStatus").value("REQUESTED"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(jsonPath("$.phoneVerified").value(true));
    }

    @Test
    void aMemberAsksToBecomeAProAndAnOwnerOpensTheShop() throws Exception {
        String pro = bearer(PRO_EMAIL);
        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro)).andExpect(status().isNotFound());

        save(pro, FORM).andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("auto-sfax"))
                .andExpect(jsonPath("$.businessName").value("Auto Sfax"))
                .andExpect(jsonPath("$.registrationNumber").value("1234567/A"))
                .andExpect(jsonPath("$.websiteUrl").value("https://autosfax.tn"))
                .andExpect(jsonPath("$.approval").value("PENDING"))
                .andExpect(jsonPath("$.approvalRequestedAt").exists())
                .andExpect(jsonPath("$.badgeStatus").value("NONE"))
                .andExpect(jsonPath("$.checks.registrationNumber").value(true))
                .andExpect(jsonPath("$.checks.publishedListing").value(true))
                .andExpect(jsonPath("$.checks.phoneVerified").doesNotExist());

        // Nothing is public before an owner approves it, and the owners get an email
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isNotFound());
        assertThat(lastEvent().get("data").get("active").asBoolean()).isFalse();
        MimeMessage alert = SMTP.awaitEmails(1).getFirst();
        assertThat(alert.getAllRecipients()[0].toString()).isEqualTo(OWNER_EMAIL);
        assertThat(TestSmtpServer.part(alert, "text/plain")).contains("Auto Sfax").contains("/account/pros")
                .doesNotContain("1234567");
        badgeRequest(pro).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("profile-not-approved"));

        mockMvc.perform(get("/users/admin/pros?approval=PENDING").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(status().isForbidden());
        decide(pro, "profile/approve", null).andExpect(status().isForbidden());
        decide(bearer(OWNER_EMAIL), "profile/approve", null).andExpect(status().isOk());

        String shop = mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isOk())
                .andExpect(jsonPath("$.businessName").value("Auto Sfax"))
                .andExpect(jsonPath("$.businessType").value("CAR_DEALER"))
                .andExpect(jsonPath("$.verified").value(false))
                .andReturn().getResponse().getContentAsString();
        // The registration number, the email and the phone never appear in a public answer
        assertThat(shop).doesNotContain("1234567").doesNotContain(PRO_EMAIL).doesNotContain("+216");

        JsonNode event = lastEvent();
        assertThat(event.get("type").asString()).isEqualTo("user.pro-updated");
        assertThat(event.get("data").get("active").asBoolean()).isTrue();
        assertThat(event.get("data").get("slug").asString()).isEqualTo("auto-sfax");
        assertThat(event.get("data").get("verified").asBoolean()).isFalse();
        assertThat(event.toString()).doesNotContain("1234567");

        // A second business with the same name gets the next address
        createAccount("other@autosfax.tn", PASSWORD, "ACTIVE");
        save(bearer("other@autosfax.tn"), FORM).andExpect(jsonPath("$.slug").value("auto-sfax-2"));
        mockMvc.perform(get("/users/pros/unknown-shop")).andExpect(status().isNotFound());
        // First alert, the approval, the second alert: all sent before the next test
        SMTP.awaitEmails(3);
    }

    @Test
    void theOwnersSeeThePendingRequestsAndApproveOne() throws Exception {
        String pro = bearer(PRO_EMAIL);
        save(pro, FORM);
        String owner = bearer(OWNER_EMAIL);
        mockMvc.perform(get("/users/admin/pros?approval=PENDING").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].approval").value("PENDING"))
                .andExpect(jsonPath("$.items[0].registrationNumber").value("1234567/A"));
        mockMvc.perform(get("/users/admin/pros?approval=MAYBE").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isBadRequest());
        // The badge queue only holds approved profiles
        mockMvc.perform(get("/users/admin/pros?status=NONE").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.items.length()").value(0));
        SMTP.awaitEmails(1);
        SMTP.purge();

        decide(owner, "profile/approve", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.approval").value("APPROVED"));
        MimeMessage mail = SMTP.awaitEmails(1).getFirst();
        assertThat(mail.getAllRecipients()[0].toString()).isEqualTo(PRO_EMAIL);
        assertThat(TestSmtpServer.part(mail, "text/plain")).contains("/pro/auto-sfax");
        decide(owner, "profile/approve", null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("profile-not-pending"));
        mockMvc.perform(get("/users/admin/pros?approval=PENDING").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(jsonPath("$.items.length()").value(0));
        assertThat(jdbc.queryForList("SELECT action FROM pro_badge_events ORDER BY id", String.class))
                .containsExactly("PROFILE_REQUESTED", "PROFILE_APPROVED");
    }

    @Test
    void aDeclinedProfileIsFixedAndSentAgain() throws Exception {
        String pro = bearer(PRO_EMAIL);
        save(pro, FORM);
        SMTP.awaitEmails(1);
        SMTP.purge();
        String owner = bearer(OWNER_EMAIL);
        decide(owner, "profile/decline", "{}").andExpect(status().isBadRequest());
        decide(owner, "profile/decline", "{\"reason\": \"Business not found\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.approval").value("DECLINED"));
        assertThat(TestSmtpServer.part(SMTP.awaitEmails(1).getFirst(), "text/plain")).contains("Business not found");
        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(jsonPath("$.approval").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("Business not found"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isNotFound());
        SMTP.purge();

        save(pro, FORM.replace("Auto   Sfax", "Auto Sfax Motors")).andExpect(jsonPath("$.approval").value("PENDING"))
                .andExpect(jsonPath("$.declineReason").doesNotExist());
        MimeMessage alert = SMTP.awaitEmails(1).getFirst();
        assertThat(alert.getAllRecipients()[0].toString()).isEqualTo(OWNER_EMAIL);
        assertThat(TestSmtpServer.part(alert, "text/plain")).contains("Auto Sfax Motors");
        decide(owner, "profile/approve", null).andExpect(status().isOk());
        SMTP.awaitEmails(2);
    }

    @Test
    void theFormIsValidated() throws Exception {
        save(bearer(PRO_EMAIL), """
                {"businessName": "A", "businessType": "BAKERY", "governorateCode": "sfax",
                 "delegationCode": "tunis.carthage", "facebookUrl": "https://evil.example/autosfax",
                 "logoKey": "listings/pro-logos/%s/%s.webp", "registrationNumber": "<script>"}"""
                .formatted(UUID.randomUUID(), UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].code").value(org.hamcrest.Matchers.containsInAnyOrder(
                        "businessName.length", "businessType.invalid", "delegationCode.invalid",
                        "logoKey.invalid", "facebookUrl.invalid", "registrationNumber.invalid")));
    }

    @Test
    void theAddressChangesAtMostOnceAMonth() throws Exception {
        String pro = bearer(PRO_EMAIL);
        save(pro, FORM).andExpect(status().isOk());
        save(pro, withSlug("auto-sfax-centre")).andExpect(status().isOk())
                .andExpect(jsonPath("$.slug").value("auto-sfax-centre"))
                .andExpect(jsonPath("$.slugChangeAllowedFrom").exists());
        save(pro, withSlug("auto-sfax-nord")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("slug.too-soon"));
        clock.advance(Duration.ofDays(31));
        save(bearer(PRO_EMAIL), withSlug("Bad Slug")).andExpect(jsonPath("$.errors[0].code").value("slug.invalid"));
        // The one alert of the first save (no new one for the edits of a pending profile)
        SMTP.awaitEmails(1);
    }

    @Test
    void theOwnerApprovesTheBadge() throws Exception {
        String pro = bearer(PRO_EMAIL);
        openShop(pro, FORM);

        when(listingCounts.published(any())).thenReturn(OptionalLong.of(0));
        badgeRequest(pro).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("published-listing-required"));
        when(listingCounts.published(any())).thenReturn(OptionalLong.empty());
        badgeRequest(pro).andExpect(status().isServiceUnavailable());
        when(listingCounts.published(any())).thenReturn(OptionalLong.of(3));
        badgeRequest(pro).andExpect(status().isOk()).andExpect(jsonPath("$.badgeStatus").value("REQUESTED"));
        badgeRequest(pro).andExpect(jsonPath("$.code").value("badge-already-requested"));
        // The owners get an email for every request
        MimeMessage alert = SMTP.awaitEmails(1).getFirst();
        assertThat(alert.getAllRecipients()[0].toString()).isEqualTo(OWNER_EMAIL);
        assertThat(TestSmtpServer.part(alert, "text/plain")).contains("Auto Sfax");
        SMTP.purge();

        // Only the owners see the requests, with the registration number to check
        mockMvc.perform(get("/users/admin/pros?status=REQUESTED").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(status().isForbidden());
        String owner = bearer(OWNER_EMAIL);
        mockMvc.perform(get("/users/admin/pros?status=REQUESTED").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].registrationNumber").value("1234567/A"))
                .andExpect(jsonPath("$.items[0].phone").value("+21620123456"));

        decide(owner, "approve", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.badgeStatus").value("VERIFIED"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(jsonPath("$.verified").value(true));
        assertThat(lastEvent().get("data").get("verified").asBoolean()).isTrue();
        MimeMessage mail = SMTP.awaitEmails(1).getFirst();
        assertThat(mail.getAllRecipients()[0].toString()).isEqualTo(PRO_EMAIL);
        // The account language is Arabic
        assertThat(TestSmtpServer.part(mail, "text/plain")).contains("Auto Sfax").contains("/ar/pro/auto-sfax");
        assertThat(jdbc.queryForList("SELECT action FROM pro_badge_events ORDER BY id", String.class))
                .containsExactly("PROFILE_REQUESTED", "PROFILE_APPROVED", "REQUESTED", "APPROVED");

        // A new business name has to be checked again
        save(pro, FORM.replace("Auto   Sfax", "Auto Sfax Motors")).andExpect(jsonPath("$.badgeStatus").value("NONE"));
    }

    @Test
    void aRefusedProGetsTheReasonAndAsksAgain() throws Exception {
        String pro = bearer(PRO_EMAIL);
        openShop(pro, FORM.replace("\"registrationNumber\": \"1234567/a\"", "\"registrationNumber\": null"));
        badgeRequest(pro).andExpect(jsonPath("$.code").value("registration-number-required"));
        save(pro, FORM);
        badgeRequest(pro).andExpect(status().isOk());
        SMTP.awaitEmails(1);
        SMTP.purge();

        String owner = bearer(OWNER_EMAIL);
        decide(owner, "refuse", "{}").andExpect(status().isBadRequest());
        decide(owner, "refuse", "{\"reason\": \"Registration number not found\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.badgeStatus").value("REFUSED"));
        assertThat(TestSmtpServer.part(SMTP.awaitEmails(1).getFirst(), "text/plain"))
                .contains("Registration number not found");
        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(jsonPath("$.refuseReason").value("Registration number not found"));
        decide(owner, "approve", null).andExpect(status().isConflict());

        badgeRequest(pro).andExpect(status().isOk()).andExpect(jsonPath("$.badgeStatus").value("REQUESTED"))
                .andExpect(jsonPath("$.refuseReason").doesNotExist());
        SMTP.awaitEmails(2);
    }

    @Test
    void theOwnerWithdrawsABadgeAndAProClosesTheirShop() throws Exception {
        String pro = bearer(PRO_EMAIL);
        openShop(pro, FORM);
        badgeRequest(pro);
        String owner = bearer(OWNER_EMAIL);
        decide(owner, "approve", null);
        decide(owner, "withdraw", "{\"reason\": \"Shop closed\"}").andExpect(jsonPath("$.badgeStatus").value("NONE"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(jsonPath("$.verified").value(false));

        mockMvc.perform(delete("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isGone());
        assertThat(lastEvent().get("data").get("active").asBoolean()).isFalse();
        mockMvc.perform(get("/users/me/pro").header(HttpHeaders.AUTHORIZATION, pro)).andExpect(status().isNotFound());

        // The address stays theirs: saving the form opens the same shop again, approved already
        save(pro, FORM).andExpect(jsonPath("$.slug").value("auto-sfax"))
                .andExpect(jsonPath("$.approval").value("APPROVED"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isOk());
        // Badge alert, approval, withdrawal
        SMTP.awaitEmails(3);
    }

    @Test
    void anInviteLinkIsUsedOnce() throws Exception {
        String owner = bearer(OWNER_EMAIL);
        String body = mockMvc.perform(post("/users/admin/pro-invites").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String code = JSON.readTree(body).get("code").asString();
        assertThat(JSON.readTree(body).get("path").asString()).isEqualTo("account/pro/join?code=" + code);

        mockMvc.perform(get("/users/pro-invites/" + code)).andExpect(status().isOk());
        String pro = bearer(PRO_EMAIL);
        // An invite link of an owner needs no review
        save(pro, FORM.replace("}", ", \"inviteCode\": \"" + code + "\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.approval").value("APPROVED"));
        mockMvc.perform(get("/users/pros/auto-sfax")).andExpect(status().isOk());
        assertThat(SMTP.received()).isEmpty();
        mockMvc.perform(get("/users/pro-invites/" + code)).andExpect(status().isNotFound());

        createAccount("late@example.tn", PASSWORD, "ACTIVE");
        save(bearer("late@example.tn"), FORM.replace("}", ", \"inviteCode\": \"" + code + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("inviteCode.invalid"));
    }

    private String withSlug(String slug) {
        return FORM.replace("}", ", \"slug\": \"" + slug + "\"}");
    }

    private ResultActions save(String bearer, String body) throws Exception {
        return mockMvc.perform(put("/users/me/pro").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** Saves the form and has an owner approve it, then forgets the emails. */
    private void openShop(String bearer, String body) throws Exception {
        save(bearer, body).andExpect(status().isOk());
        decide(bearer(OWNER_EMAIL), "profile/approve", null).andExpect(status().isOk());
        SMTP.awaitEmails(2);
        SMTP.purge();
    }

    private ResultActions badgeRequest(String bearer) throws Exception {
        return mockMvc.perform(post("/users/me/pro/badge-request").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions decide(String owner, String action, String body) throws Exception {
        var request = post("/users/admin/pros/" + proId + "/" + action).header(HttpHeaders.AUTHORIZATION, owner);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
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
}
