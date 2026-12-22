package com.soukly.user.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class OriginPolicyTests {

    /** The web site, then the mobile app on Android and on iOS (MOB-02), as in CORS_ALLOWED_ORIGINS on the VM. */
    private final OriginPolicy policy = policy(
            List.of("https://soukly.example", "https://localhost", "capacitor://localhost"),
            List.of("https://localhost", "capacitor://localhost"));

    @ParameterizedTest
    @ValueSource(strings = { "https://soukly.example", "https://localhost", "capacitor://localhost" })
    void acceptsTheSiteAndTheMobileApp(String origin) {
        assertThatCode(() -> policy.check(from(origin, null))).doesNotThrowAnyException();
    }

    @Test
    void refusesAnotherOriginOrNone() {
        assertThatThrownBy(() -> policy.check(from("http://localhost", null)))
                .isInstanceOf(ForbiddenOriginException.class);
        assertThatThrownBy(() -> policy.check(from(null, null))).isInstanceOf(ForbiddenOriginException.class);
    }

    // --- MOB-03: X-Soukly-Client ----------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = { "https://localhost", "capacitor://localhost", "capacitor://localhost/" })
    void theMobileHeaderFromTheAppIsTheNativeFlow(String origin) {
        assertThat(policy.mobileClient(from(origin, "mobile"))).isTrue();
        assertThat(policy.mobileClient(from(origin, "MOBILE"))).isTrue();
    }

    @Test
    void withoutTheMobileHeaderItIsTheWebFlow() {
        assertThat(policy.mobileClient(from("capacitor://localhost", null))).isFalse();
        assertThat(policy.mobileClient(from("capacitor://localhost", "web"))).isFalse();
        assertThat(policy.mobileClient(from("https://evil.example", null))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "https://soukly.example", "https://evil.example", "" })
    void theMobileHeaderFromAnotherOriginIsRefused(String origin) {
        assertThatThrownBy(() -> policy.mobileClient(from(origin, "mobile")))
                .isInstanceOf(ForbiddenOriginException.class);
        assertThatThrownBy(() -> policy.mobileClient(from(null, "mobile")))
                .isInstanceOf(ForbiddenOriginException.class);
    }

    @Test
    void anAppOriginMissingFromTheAllowedOriginsGetsNoNativeFlow() {
        OriginPolicy webOnly = policy(List.of("https://soukly.example"),
                List.of("https://localhost", "capacitor://localhost"));

        assertThatThrownBy(() -> webOnly.mobileClient(from("capacitor://localhost", "mobile")))
                .isInstanceOf(ForbiddenOriginException.class);
    }

    @Test
    void aWildcardAppOriginIsRefusedAtStartup() {
        assertThatThrownBy(() -> policy(List.of("https://soukly.example"), List.of("*")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static OriginPolicy policy(List<String> allowed, List<String> mobile) {
        return new OriginPolicy(new SessionProperties(Duration.ofDays(30), "/api/users", true, allowed, mobile,
                Duration.ofDays(7),
                new SessionProperties.Throttle(5, Duration.ofSeconds(30), Duration.ofMinutes(15), Duration.ofDays(1))));
    }

    private static MockHttpServletRequest from(String origin, String client) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/users/refresh");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        if (client != null) {
            request.addHeader("X-Soukly-Client", client);
        }
        return request;
    }
}
