package com.soukly.user.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.soukly.user.account.Language;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;

import tools.jackson.databind.json.JsonMapper;

/** The Gherkin scenarios of VER-01, with a provider that records the codes instead of sending them. */
@ExtendWith(OutputCaptureExtension.class)
class PhoneVerificationTests extends IntegrationTest {

    private static final String EMAIL = "sami@example.tn";
    private static final String OTHER_EMAIL = "karim@example.tn";
    private static final String PASSWORD = "Jasmin-de-Carthage-2026";
    private static final String NUMBER = "+21620123456";
    private static final String NEW_NUMBER = "+21698765432";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    private PhoneVerificationPurge purge;

    private UUID userId;
    private String bearer;

    @BeforeEach
    void member() throws Exception {
        userId = createAccount(EMAIL, PASSWORD, "ACTIVE");
        bearer = bearer(EMAIL);
    }

    @Test
    void aMemberVerifiesTheirNumberAndTheirListingsShowIt(CapturedOutput output) throws Exception {
        readStatus(bearer).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.channels[0]").value("WHATSAPP"))
                .andExpect(jsonPath("$.channels[1]").value("SMS"))
                .andExpect(jsonPath("$.verified").value(false))
                .andExpect(jsonPath("$.pending").doesNotExist());

        send(bearer, null).andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending.channel").value("WHATSAPP"))
                .andExpect(jsonPath("$.pending.phone").value("+216 •• ••• 456"))
                .andExpect(jsonPath("$.pending.newNumber").value(false))
                .andExpect(jsonPath("$.pending.expiresAt").exists());
        TestOtpSenderAssert.sent(otp.last(), OtpChannel.WHATSAPP, NUMBER, Language.AR);
        String code = otp.last().code();
        assertThat(code).matches("\\d{6}");
        assertThat(jdbc.queryForObject("SELECT code_hash FROM phone_verifications", String.class)).doesNotContain(code);

        confirm(bearer, code).andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.verifiedAt").exists())
                .andExpect(jsonPath("$.pending").doesNotExist());
        mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.phoneVerified").value(true));
        mockMvc.perform(get("/internal/users/{id}/public-profile", userId).header("X-Internal-Token", INTERNAL_TOKEN))
                .andExpect(jsonPath("$.phoneVerified").value(true));
        send(bearer, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("phone-already-verified"));
        // The logs of the service never hold the code nor the whole number (the requests printed by MockMvc do)
        assertThat(output.getAll().lines().filter(line -> line.contains("--- [user-service]")))
                .isNotEmpty()
                .noneMatch(line -> line.contains(code) || line.contains("20123456"));
    }

    @Test
    void theCodeDiesAfterFiveWrongTries() throws Exception {
        send(bearer, null).andExpect(status().isAccepted());
        String code = otp.last().code();
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int left = 4; left >= 0; left--) {
            confirm(bearer, wrong).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.type").value("urn:soukly:problem:code-invalid"))
                    .andExpect(jsonPath("$.attemptsLeft").value(left));
        }
        confirm(bearer, code).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("code-expired"));
        confirm(bearer, "12a456").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("code.invalid"));
        readStatus(bearer).andExpect(jsonPath("$.verified").value(false));
    }

    @Test
    void aCodeWorksTenMinutes() throws Exception {
        send(bearer, null);
        String code = otp.last().code();
        clock.advance(Duration.ofMinutes(10));
        confirm(bearer, code).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("code-expired"));
    }

    @Test
    void threeCodesAnHourOneAMinute() throws Exception {
        send(bearer, null).andExpect(status().isAccepted());
        send(bearer, null).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("code-too-soon"))
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, "60"));
        clock.advance(Duration.ofSeconds(61));
        // "Send by SMS instead" once the minute is over: a new code, the previous one no longer works
        String first = otp.last().code();
        send(bearer, "{\"channel\": \"SMS\"}").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending.channel").value("SMS"));
        assertThat(otp.last().channel()).isEqualTo(OtpChannel.SMS);
        if (!first.equals(otp.last().code())) {
            confirm(bearer, first).andExpect(status().isBadRequest());
        }
        clock.advance(Duration.ofSeconds(61));
        send(bearer, null).andExpect(status().isAccepted());
        clock.advance(Duration.ofSeconds(61));
        send(bearer, null).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("code-limit-reached"))
                // The first code leaves the hour 57 minutes and 57 seconds from now
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, Long.toString(3600 - 3 * 61)));
        clock.advance(Duration.ofHours(1));
        send(bearer(EMAIL), null).andExpect(status().isAccepted());
        assertThat(otp.sent()).hasSize(4);
    }

    @Test
    void aCodeThatCouldNotBeSentDoesNotCount() throws Exception {
        otp.failNext();
        send(bearer, null).andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("code-delivery-failed"));
        send(bearer, null).andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM phone_verifications", Integer.class)).isEqualTo(1);
    }

    @Test
    void aVerifiedMemberChangesTheirNumberOnlyOnceTheNewCodeIsTyped() throws Exception {
        verify(bearer);
        mockMvc.perform(patch("/users/me").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType("application/merge-patch+json").content("{\"phone\": \"98765432\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("phone.verification-required"));

        clock.advance(Duration.ofSeconds(61));
        send(bearer, "{\"phone\": \"98 765 432\"}").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.pending.newNumber").value(true))
                .andExpect(jsonPath("$.pending.phone").value("+216 •• ••• 432"));
        assertThat(otp.last().phone()).isEqualTo(NEW_NUMBER);
        // Until then the old number stays, verified
        readStatus(bearer).andExpect(jsonPath("$.phone").value(NUMBER)).andExpect(jsonPath("$.verified").value(true));

        confirm(bearer, otp.last().code()).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value(NEW_NUMBER))
                .andExpect(jsonPath("$.verified").value(true));
        mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.phone").value(NEW_NUMBER));
    }

    @Test
    void aNumberVerifiedByAnotherAccountCannotBeVerifiedAgain() throws Exception {
        verify(bearer);
        createAccount(OTHER_EMAIL, PASSWORD, "ACTIVE");
        String other = bearer(OTHER_EMAIL);

        send(other, null).andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:phone-taken"))
                .andExpect(jsonPath("$.detail").value("This number is already used by another account."));
        assertThat(otp.sent()).hasSize(1);
        // A closed account frees the number
        jdbc.update("UPDATE users SET status = 'DELETED', deleted_at = now() WHERE id = ?", userId);
        // The limits are per number too: one code a minute
        send(other, null).andExpect(status().isTooManyRequests());
        clock.advance(Duration.ofSeconds(61));
        send(other, null).andExpect(status().isAccepted());
    }

    @Test
    void phoneVerificationIsHiddenWithoutAChannel() throws Exception {
        otp.onlyChannels();
        whatsappLink.off();
        readStatus(bearer).andExpect(jsonPath("$.available").value(false)).andExpect(jsonPath("$.channels").isEmpty());
        send(bearer, null).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("phone-verification-unavailable"));
        otp.onlyChannels(OtpChannel.SMS);
        send(bearer, "{\"channel\": \"WHATSAPP\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("channel"));
        send(bearer, null).andExpect(status().isAccepted()).andExpect(jsonPath("$.pending.channel").value("SMS"));
    }

    @Test
    void theCodesSentAreErasedAfterTwoDays() throws Exception {
        send(bearer, null);
        purge.purge();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM phone_verifications", Integer.class)).isEqualTo(1);
        clock.advance(Duration.ofDays(2).plusSeconds(1));
        purge.purge();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM phone_verifications", Integer.class)).isZero();
    }

    @Test
    void theEndpointsNeedASession() throws Exception {
        mockMvc.perform(get("/users/me/phone/verification")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/users/me/phone/verification")).andExpect(status().isUnauthorized());
    }

    private void verify(String bearer) throws Exception {
        send(bearer, null).andExpect(status().isAccepted());
        confirm(bearer, otp.last().code()).andExpect(status().isOk());
    }

    private ResultActions readStatus(String bearer) throws Exception {
        return mockMvc.perform(get("/users/me/phone/verification").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions send(String bearer, String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/users/me/phone/verification")
                .header(HttpHeaders.AUTHORIZATION, bearer);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private ResultActions confirm(String bearer, String code) throws Exception {
        return mockMvc.perform(post("/users/me/phone/verification/confirm").header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\": \"" + code + "\"}"));
    }

    private String bearer(String email) throws Exception {
        String body = new SessionCalls(mockMvc).login(email, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JSON.readTree(body).get("accessToken").asString();
    }

    /** Checks of a recorded code. */
    private static final class TestOtpSenderAssert {

        static void sent(com.soukly.user.support.TestOtpSender.Sent sent, OtpChannel channel, String phone,
                Language language) {
            assertThat(sent.channel()).isEqualTo(channel);
            assertThat(sent.phone()).isEqualTo(phone);
            assertThat(sent.language()).isEqualTo(language);
        }
    }
}
