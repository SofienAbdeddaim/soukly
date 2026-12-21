package com.soukly.user.session;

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
    private final OriginPolicy policy = new OriginPolicy(new SessionProperties(Duration.ofDays(30), "/api/users", true,
            List.of("https://soukly.example", "https://localhost", "capacitor://localhost"), Duration.ofDays(7),
            new SessionProperties.Throttle(5, Duration.ofSeconds(30), Duration.ofMinutes(15), Duration.ofDays(1))));

    @ParameterizedTest
    @ValueSource(strings = { "https://soukly.example", "https://localhost", "capacitor://localhost" })
    void acceptsTheSiteAndTheMobileApp(String origin) {
        assertThatCode(() -> policy.check(from(origin))).doesNotThrowAnyException();
    }

    @Test
    void refusesAnotherOriginOrNone() {
        assertThatThrownBy(() -> policy.check(from("http://localhost"))).isInstanceOf(ForbiddenOriginException.class);
        assertThatThrownBy(() -> policy.check(from(null))).isInstanceOf(ForbiddenOriginException.class);
    }

    private static MockHttpServletRequest from(String origin) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/users/refresh");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        return request;
    }
}
