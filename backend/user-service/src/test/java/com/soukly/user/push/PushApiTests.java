package com.soukly.user.push;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;

/**
 * Devices and notification settings of an account (MOB-06): {@code /users/me/devices} and
 * {@code /users/me/notifications}, and the devices forgotten with the account.
 */
class PushApiTests extends IntegrationTest {

    static final String EMAIL = "amira@example.tn";
    static final String PASSWORD = "Jasmin-de-Carthage-2026";
    static final String TOKEN = "fcm-token:APA91b" + "x".repeat(140);

    private UUID userId;
    private String accessToken;

    @BeforeEach
    void signIn() throws Exception {
        userId = createAccount(EMAIL, PASSWORD, "ACTIVE");
        accessToken = accessToken(EMAIL, PASSWORD);
    }

    @Test
    void theAppRecordsItsDeviceOnceAndForgetsItAtSignOut() throws Exception {
        String id = register(accessToken, TOKEN, "android", "1.4.0")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andReturn().getResponse().getContentAsString();
        UUID deviceId = UUID.fromString(JsonPath.read(id, "$.id"));
        assertThat(jdbc.queryForMap("SELECT user_id, platform, app_version FROM push_devices WHERE token = ?", TOKEN))
                .containsEntry("user_id", userId).containsEntry("platform", "ANDROID")
                .containsEntry("app_version", "1.4.0");

        // Every start of the app records it again: the same device
        clock.advance(Duration.ofMinutes(5));
        register(accessToken, TOKEN, "ANDROID", "1.5.0").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(deviceId.toString()));
        assertThat(devices(userId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT app_version FROM push_devices WHERE id = ?", String.class, deviceId))
                .isEqualTo("1.5.0");

        authorized(delete("/users/me/devices/{id}", deviceId)).andExpect(status().isNoContent());
        assertThat(devices(userId)).isZero();
        // Already forgotten: the same answer
        authorized(delete("/users/me/devices/{id}", deviceId)).andExpect(status().isNoContent());
    }

    @Test
    void aDeviceSignedInWithAnotherAccountMovesToIt() throws Exception {
        register(accessToken, TOKEN, "ios", null).andExpect(status().isCreated());
        UUID other = createAccount("sami@example.tn", PASSWORD, "ACTIVE");

        register(accessToken("sami@example.tn", PASSWORD), TOKEN, "ios", null).andExpect(status().isCreated());

        assertThat(devices(userId)).isZero();
        assertThat(devices(other)).isEqualTo(1);
    }

    @Test
    void aMemberCannotForgetTheDeviceOfAnotherAccount() throws Exception {
        UUID other = createAccount("sami@example.tn", PASSWORD, "ACTIVE");
        String body = register(accessToken("sami@example.tn", PASSWORD), TOKEN, "ios", null).andReturn()
                .getResponse().getContentAsString();

        authorized(delete("/users/me/devices/{id}", JsonPath.<String>read(body, "$.id")))
                .andExpect(status().isNoContent());

        assertThat(devices(other)).isEqualTo(1);
    }

    @Test
    void anAccountKeepsItsTenDevicesSeenLast() throws Exception {
        for (int i = 0; i < 11; i++) {
            register(accessToken, "token-" + i, "android", null).andExpect(status().isCreated());
            clock.advance(Duration.ofMinutes(1));
        }

        assertThat(devices(userId)).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_devices WHERE token = 'token-0'", Integer.class))
                .isZero();
    }

    @Test
    void anInvalidDeviceIsRefusedWithItsFields() throws Exception {
        register(accessToken, "not a token", "windows", "1.0 beta")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:validation-failed"))
                .andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder("token", "platform",
                        "appVersion")));
        assertThat(devices(userId)).isZero();
    }

    @Test
    void withoutAccessTokenNothingIsRecorded() throws Exception {
        mockMvc.perform(post("/users/me/devices").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\": \"" + TOKEN + "\", \"platform\": \"android\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/users/me/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyNotificationIsOnUntilTheMemberTurnsItOff() throws Exception {
        authorized(get("/users/me/notifications")).andExpect(status().isOk())
                .andExpect(jsonPath("$.listingExpiring").value(true))
                .andExpect(jsonPath("$.postPublished").value(true))
                .andExpect(jsonPath("$.postFailed").value(true))
                .andExpect(jsonPath("$.newMessage").value(true))
                .andExpect(jsonPath("$.newMessageEmail").value(true));

        authorized(put("/users/me/notifications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingExpiring\": true, \"postPublished\": false, \"postFailed\": true,"
                        + " \"newMessageEmail\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postPublished").value(false))
                .andExpect(jsonPath("$.newMessageEmail").value(false));

        // The app of MOB-06 sends the first three only: the switches of CHAT-03 keep their value
        authorized(put("/users/me/notifications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingExpiring\": true, \"postPublished\": false, \"postFailed\": true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newMessage").value(true))
                .andExpect(jsonPath("$.newMessageEmail").value(false));

        authorized(get("/users/me/notifications"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.listingExpiring").value(true))
                .andExpect(jsonPath("$.postPublished").value(false))
                .andExpect(jsonPath("$.postFailed").value(true));
    }

    @Test
    void aSettingCannotBeLeftOut() throws Exception {
        authorized(put("/users/me/notifications").contentType(MediaType.APPLICATION_JSON)
                .content("{\"listingExpiring\": false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(containsInAnyOrder(
                        "postPublished", "postFailed")));
    }

    @Test
    void theDeletionOfTheAccountForgetsItsDevices() throws Exception {
        register(accessToken, TOKEN, "android", null).andExpect(status().isCreated());

        authorized(delete("/users/me").header(HttpHeaders.ORIGIN, FRONT_ORIGIN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isNoContent());

        assertThat(devices(userId)).isZero();
    }

    private ResultActions register(String token, String fcmToken, String platform, String appVersion)
            throws Exception {
        return mockMvc.perform(post("/users/me/devices").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\": \"" + fcmToken + "\", \"platform\": \"" + platform + "\", \"appVersion\": "
                        + (appVersion == null ? "null" : "\"" + appVersion + "\"") + "}"));
    }

    private ResultActions authorized(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken));
    }

    private String accessToken(String email, String password) throws Exception {
        MvcResult login = new SessionCalls(mockMvc).login(email, password).andExpect(status().isOk()).andReturn();
        return JsonPath.read(login.getResponse().getContentAsString(), "$.accessToken");
    }

    private int devices(UUID owner) {
        return jdbc.queryForObject("SELECT count(*) FROM push_devices WHERE user_id = ?", Integer.class, owner);
    }
}
