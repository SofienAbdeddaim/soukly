package com.soukly.user.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;
import com.soukly.user.support.TestWhatsAppLink;

import tools.jackson.databind.json.JsonMapper;

/**
 * Verification by a WhatsApp message from the member (VER-01, free way): the code shown on the page, sent from the
 * member's WhatsApp, reaches the Cloud API webhook, signed by Meta.
 */
class WhatsAppLinkTests extends IntegrationTest {

    private static final String EMAIL = "sami@example.tn";
    private static final String PASSWORD = "Jasmin-de-Carthage-2026";
    private static final String NUMBER = "21620123456";
    private static final String NEW_NUMBER = "21698765432";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private String bearer;

    @BeforeEach
    void member() throws Exception {
        createAccount(EMAIL, PASSWORD, "ACTIVE");
        signIn();
    }

    private void signIn() throws Exception {
        String body = new SessionCalls(mockMvc).login(EMAIL, PASSWORD).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        bearer = "Bearer " + JSON.readTree(body).get("accessToken").asString();
    }

    @Test
    void aMemberVerifiesTheirNumberBySendingTheCodeOnWhatsApp() throws Exception {
        readStatus().andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.whatsappNumber").value(TestWhatsAppLink.NUMBER))
                .andExpect(jsonPath("$.link").doesNotExist());

        String code = code(start(null).andExpect(status().isOk())
                .andExpect(jsonPath("$.link.phone").value("+216 •• ••• 456"))
                .andExpect(jsonPath("$.link.newNumber").value(false))
                .andExpect(jsonPath("$.link.expiresAt").exists()));
        assertThat(code).matches("SK-[2-9A-HJKMNP-Z]{6}");
        // Tapping again keeps the code of the message already typed in
        assertThat(code(start(null))).isEqualTo(code);

        webhook(message(NUMBER, "Bonjour Soukly ! Mon code de vérification : " + code)).andExpect(status().isOk());

        readStatus().andExpect(jsonPath("$.verified").value(true)).andExpect(jsonPath("$.link").doesNotExist());
        mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.phoneVerified").value(true));
        assertThat(whatsappLink.replies()).singleElement()
                .satisfies(reply -> assertThat(reply.phone()).isEqualTo("+" + NUMBER))
                .satisfies(reply -> assertThat(reply.text()).contains("تم التحقق"));

        // Meta delivers the same message again: nothing more happens
        webhook(message(NUMBER, code)).andExpect(status().isOk());
        assertThat(whatsappLink.replies()).hasSize(1);
        start(null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("phone-already-verified"));
    }

    @Test
    void theCodeOnlyWorksFromTheNumberItWasAskedFor() throws Exception {
        String code = code(start(null));

        webhook(message(NEW_NUMBER, code.toLowerCase().replace("-", " "))).andExpect(status().isOk());
        readStatus().andExpect(jsonPath("$.verified").value(false)).andExpect(jsonPath("$.link.code").value(code));
        assertThat(whatsappLink.replies()).singleElement()
                .satisfies(reply -> assertThat(reply.phone()).isEqualTo("+" + NEW_NUMBER));

        webhook(message(NUMBER, code)).andExpect(status().isOk());
        readStatus().andExpect(jsonPath("$.verified").value(true));
    }

    @Test
    void aVerifiedMemberChangesTheirNumberWithAMessageFromTheNewOne() throws Exception {
        webhook(message(NUMBER, code(start(null))));
        String code = code(start("{\"phone\": \"+" + NEW_NUMBER + "\"}")
                .andExpect(jsonPath("$.link.newNumber").value(true)));

        webhook(message(NEW_NUMBER, code)).andExpect(status().isOk());

        mockMvc.perform(get("/users/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(jsonPath("$.phone").value("+" + NEW_NUMBER))
                .andExpect(jsonPath("$.phoneVerified").value(true));
    }

    @Test
    void aCodeWorksThirtyMinutes() throws Exception {
        String code = code(start(null));
        clock.advance(Duration.ofMinutes(31));
        // The access token is shorter-lived than the code
        signIn();
        readStatus().andExpect(jsonPath("$.link").doesNotExist());

        webhook(message(NUMBER, code)).andExpect(status().isOk());

        readStatus().andExpect(jsonPath("$.verified").value(false));
        assertThat(whatsappLink.replies()).hasSize(1);
    }

    @Test
    void anUnsignedCallChangesNothing() throws Exception {
        String code = code(start(null));
        byte[] body = message(NUMBER, code).getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/users/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/users/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", "sha256=" + "0".repeat(64)))
                .andExpect(status().isUnauthorized());

        readStatus().andExpect(jsonPath("$.verified").value(false));
    }

    @Test
    void metaChecksTheWebhookWithTheVerifyToken() throws Exception {
        mockMvc.perform(get("/users/whatsapp/webhook").param("hub.mode", "subscribe")
                .param("hub.verify_token", TestWhatsAppLink.VERIFY_TOKEN).param("hub.challenge", "1158201444"))
                .andExpect(status().isOk()).andExpect(content().string("1158201444"));
        mockMvc.perform(get("/users/whatsapp/webhook").param("hub.mode", "subscribe")
                .param("hub.verify_token", "wrong").param("hub.challenge", "1158201444"))
                .andExpect(status().isForbidden());
    }

    @Test
    void otherWebhookCallsAreAcknowledged() throws Exception {
        webhook("{\"object\":\"whatsapp_business_account\",\"entry\":[{\"changes\":[{\"field\":\"messages\","
                + "\"value\":{\"statuses\":[{\"status\":\"delivered\"}]}}]}]}").andExpect(status().isOk());
        webhook(message(NUMBER, "Bonjour")).andExpect(status().isOk());
        webhook("not json").andExpect(status().isOk());
        assertThat(whatsappLink.replies()).isEmpty();
    }

    @Test
    void theWhatsAppLinkIsHiddenWhenItIsOff() throws Exception {
        whatsappLink.off();
        readStatus().andExpect(jsonPath("$.whatsappNumber").doesNotExist());
        start(null).andExpect(status().isNotFound());
        webhook(message(NUMBER, "SK-ABCDEF")).andExpect(status().isNotFound());
    }

    @Test
    void theCodeIsFoundInTheMessage() {
        assertThat(WhatsAppLinkService.code("Mon code : SK-7KQ2M9 merci")).contains("SK-7KQ2M9");
        assertThat(WhatsAppLinkService.code("sk7kq2m9")).contains("SK-7KQ2M9");
        assertThat(WhatsAppLinkService.code("رمزي SK-7KQ2M9")).contains("SK-7KQ2M9");
        assertThat(WhatsAppLinkService.code("ASK-7KQ2M9")).isEmpty();
        assertThat(WhatsAppLinkService.code("SK-7KQ2M90")).isEmpty();
        assertThat(WhatsAppLinkService.code("Bonjour Soukly")).isEmpty();
    }

    private ResultActions readStatus() throws Exception {
        return mockMvc.perform(get("/users/me/phone/verification").header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private ResultActions start(String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/users/me/phone/verification/whatsapp")
                .header(HttpHeaders.AUTHORIZATION, bearer);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private static String code(ResultActions started) throws Exception {
        return JSON.readTree(started.andReturn().getResponse().getContentAsString()).at("/link/code").asString();
    }

    private ResultActions webhook(String body) throws Exception {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(TestWhatsAppLink.APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mockMvc.perform(post("/users/whatsapp/webhook").contentType(MediaType.APPLICATION_JSON).content(bytes)
                .header("X-Hub-Signature-256", "sha256=" + HexFormat.of().formatHex(mac.doFinal(bytes))));
    }

    /** A text message as the Cloud API delivers it. */
    private static String message(String from, String text) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"102290129340398","changes":[{"field":"messages",
                "value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"%s",
                "phone_number_id":"106540352242922"},"contacts":[{"profile":{"name":"Sami"},"wa_id":"%s"}],
                "messages":[{"from":"%s","id":"wamid.HBgLMjE2","timestamp":"1767000000","type":"text",
                "text":{"body":%s}}]}}]}]}""".formatted(TestWhatsAppLink.NUMBER, from, from,
                JSON.writeValueAsString(text));
    }
}
