package com.soukly.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient.ResponseSpec;

import com.soukly.gateway.support.GatewayIntegrationTest;

// These tests use up the login, register, resend, password, email confirmation, search, view and visit ping budgets of the gateway.
// Their own context (the extra property changes the context cache key) keeps requests of the other test classes
// (CorsTests and RoutingTests search) out of these budgets whatever the class order, and leaves the budgets of the
// shared context untouched; it is closed afterwards.
@TestPropertySource(properties = "soukly.test.context=rate-limit")
@DirtiesContext
class RateLimitTests extends GatewayIntegrationTest {

    @Test
    void eleventhLoginWithinAMinuteIsTooManyRequests() {
        for (int i = 0; i < 10; i++) {
            login().expectStatus().isOk();
        }

        login().expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
                .expectHeader().value(HttpHeaders.RETRY_AFTER, value -> assertThat(Integer.parseInt(value)).isPositive())
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("urn:soukly:problem:too-many-requests")
                .jsonPath("$.status").isEqualTo(429)
                .jsonPath("$.requestId").exists();

        assertThat(USER_SERVICE.received()).hasSize(10);
    }

    @Test
    void verificationResendIsPublicAndLimitedWithItsOwnBudget() {
        for (int i = 0; i < 10; i++) {
            resend().expectStatus().isOk();
        }

        resend().expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
                .expectHeader().exists(HttpHeaders.RETRY_AFTER);
        assertThat(USER_SERVICE.received()).hasSize(10);
    }

    @Test
    void passwordForgotResetAndEmailConfirmArePublicAndLimitedWithTheirOwnBudgets() {
        for (String path : new String[] { "/api/users/password/forgot", "/api/users/password/reset",
                "/api/users/email/confirm" }) {
            for (int i = 0; i < 10; i++) {
                post(path).expectStatus().isOk();
            }

            post(path).expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
                    .expectHeader().exists(HttpHeaders.RETRY_AFTER)
                    .expectBody().jsonPath("$.type").isEqualTo("urn:soukly:problem:too-many-requests");
        }
        assertThat(USER_SERVICE.received()).hasSize(30);
    }

    @Test
    void spoofedForwardedForFromAnUntrustedClientIsIgnored() {
        // No trusted proxy is configured: every request counts for the connection IP, whatever X-Forwarded-For says.
        for (int i = 0; i < 10; i++) {
            register("203.0.113." + i);
        }

        register("203.0.113.99").expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(USER_SERVICE.received()).hasSizeLessThanOrEqualTo(10);
    }

    @Test
    void searchIsLimitedToOneHundredTwentyPerMinuteButNotTheReadingOfAListing() {
        for (int i = 0; i < 120; i++) {
            search().expectStatus().isOk();
        }
        // The bucket refills by 2 per second while the 120 searches run: a few more may pass before the 429
        int extra = 0;
        EntityExchangeResult<String> refused = search().expectBody(String.class).returnResult();
        while (refused.getStatus().is2xxSuccessful()) {
            extra++;
            assertThat(extra).isLessThan(10);
            refused = search().expectBody(String.class).returnResult();
        }

        assertThat(refused.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
        assertThat(refused.getResponseBody()).contains("urn:soukly:problem:too-many-requests");
        client.get().uri("/api/listings/42").exchange().expectStatus().isOk();
        assertThat(LISTING_SERVICE.received()).hasSize(120 + extra + 1);
    }

    @Test
    void viewsArePublicAndLimitedToSixtyPerMinuteWithTheirOwnBudget() {
        for (int i = 0; i < 60; i++) {
            view().expectStatus().isOk();
        }
        // The bucket refills by 1 per second while the 60 views run: a few more may pass before the 429
        int extra = 0;
        EntityExchangeResult<String> refused = view().expectBody(String.class).returnResult();
        while (refused.getStatus().is2xxSuccessful()) {
            extra++;
            assertThat(extra).isLessThan(10);
            refused = view().expectBody(String.class).returnResult();
        }

        assertThat(refused.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refused.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isNotBlank();
        assertThat(LISTING_SERVICE.received()).hasSize(60 + extra);
        assertThat(LISTING_SERVICE.received().getFirst().headers().getFirst("X-Visitor-Id"))
                .isEqualTo("9b2f4c1e-7a3d-4e8b-9c0a-1f2e3d4c5b6a");
    }

    @Test
    void visitPingsArePublicAndLimitedToThirtyPerMinuteWithTheirOwnBudget() {
        for (int i = 0; i < 30; i++) {
            ping().expectStatus().isOk();
        }
        // The bucket refills by 1 every 2 seconds while the 30 pings run: a few more may pass before the 429
        int extra = 0;
        EntityExchangeResult<String> refused = ping().expectBody(String.class).returnResult();
        while (refused.getStatus().is2xxSuccessful()) {
            extra++;
            assertThat(extra).isLessThan(10);
            refused = ping().expectBody(String.class).returnResult();
        }

        assertThat(refused.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(USER_SERVICE.received()).hasSize(30 + extra);
    }

    private ResponseSpec ping() {
        return client.post().uri("/api/traffic/pings")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }

    private ResponseSpec view() {
        return client.post().uri("/api/listings/42/views")
                .header("X-Visitor-Id", "9b2f4c1e-7a3d-4e8b-9c0a-1f2e3d4c5b6a")
                .exchange();
    }

    private ResponseSpec search() {
        return client.get().uri("/api/listings?q=peugeot").exchange();
    }

    private ResponseSpec login() {
        return client.post().uri("/api/users/login")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }

    private ResponseSpec resend() {
        return post("/api/users/verify-email/resend");
    }

    private ResponseSpec post(String path) {
        return client.post().uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }

    private ResponseSpec register(String forwardedFor) {
        return client.post().uri("/api/users/register")
                .header("X-Forwarded-For", forwardedFor)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange();
    }
}
