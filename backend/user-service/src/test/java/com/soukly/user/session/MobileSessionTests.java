package com.soukly.user.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.soukly.user.support.IntegrationTest;
import com.soukly.user.support.SessionCalls;
import com.soukly.user.token.OpaqueTokens;

import jakarta.servlet.http.Cookie;

/**
 * The native flow of the mobile app (MOB-03): {@code X-Soukly-Client: mobile} from an origin of the app, the refresh
 * token in the JSON bodies and never in a cookie, with the rotation, reuse detection and lifetime of AUTH-02.
 */
@ExtendWith(OutputCaptureExtension.class)
class MobileSessionTests extends IntegrationTest {

    private static final String EMAIL = "amira@example.tn";
    private static final String PASSWORD = "Jasmin-de-Carthage-2026";

    private SessionCalls calls;
    private UUID userId;

    @BeforeEach
    void setUp() {
        calls = new SessionCalls(mockMvc);
        userId = createAccount(EMAIL, PASSWORD, "ACTIVE");
    }

    // --- Scenario: stay signed in ---------------------------------------------------------------------------

    @Test
    void loginReturnsTheRefreshTokenInTheBodyAndSetsNoCookie() throws Exception {
        MvcResult login = calls.mobileLogin(EMAIL, PASSWORD, APP_ORIGIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.id").value(userId.toString()))
                .andExpect(jsonPath("$.firstLogin").value(true))
                .andReturn();

        String refreshToken = SessionCalls.bodyRefreshToken(login);
        assertThat(OpaqueTokens.isPlausible(refreshToken)).isTrue();
        assertThat(login.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        assertThat(login.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class,
                OpaqueTokens.sha256Hex(refreshToken))).isOne();
    }

    @Test
    void reopeningTheAppDaysLaterRefreshesWithTheStoredTokenAndNoCookie() throws Exception {
        String stored = signIn();

        clock.advance(Duration.ofDays(29));
        MvcResult refresh = calls.mobileRefresh(stored, APP_ORIGIN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.id").value(userId.toString()))
                .andExpect(jsonPath("$.firstLogin").value(false))
                .andReturn();

        String rotated = SessionCalls.bodyRefreshToken(refresh);
        assertThat(rotated).isNotEqualTo(stored);
        assertThat(refresh.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
        // Same family, renewed for 30 days from now, as on the web.
        assertThat(jdbc.queryForList("SELECT DISTINCT family_id FROM refresh_tokens")).hasSize(1);
        assertThat(jdbc.queryForObject(
                "SELECT expires_at = ?::timestamptz + interval '30 days' FROM refresh_tokens WHERE token_hash = ?",
                Boolean.class, clock.instant().toString(), OpaqueTokens.sha256Hex(rotated))).isTrue();
    }

    @Test
    void theAppNeverUsesACookieEvenIfOneIsSent() throws Exception {
        String stored = signIn();

        // A token in a cookie but none in the body: the native flow reads the body only.
        calls.mobileRefresh(null, APP_ORIGIN)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:session-expired"));
        mockMvc.perform(post("/users/refresh").header(SessionCalls.MOBILE_HEADER, "mobile")
                .header(HttpHeaders.ORIGIN, APP_ORIGIN).cookie(new Cookie(SessionCalls.COOKIE, stored)))
                .andExpect(status().isUnauthorized());

        calls.mobileRefresh(stored, APP_ORIGIN).andExpect(status().isOk());
    }

    @Test
    void anExpiredTokenIsSessionExpired() throws Exception {
        String stored = signIn();

        clock.advance(Duration.ofDays(30).plusSeconds(1));
        calls.mobileRefresh(stored, APP_ORIGIN)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:session-expired"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist());
    }

    // --- Scenario: reuse detection --------------------------------------------------------------------------

    @Test
    void aRotatedTokenPresentedAgainRevokesTheSession(CapturedOutput output) throws Exception {
        String stolen = signIn();
        String latest = SessionCalls.bodyRefreshToken(calls.mobileRefresh(stolen, APP_ORIGIN).andReturn());

        calls.mobileRefresh(stolen, APP_ORIGIN)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:session-revoked"));
        calls.mobileRefresh(latest, APP_ORIGIN)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:session-revoked"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL",
                Integer.class)).isZero();
        assertThat(output.getAll()).contains("Replaced refresh token presented again")
                .doesNotContain(stolen, latest);
    }

    // --- Logout ---------------------------------------------------------------------------------------------

    @Test
    void logoutRevokesTheStoredTokenAndSetsNoCookie() throws Exception {
        String stored = signIn();

        MvcResult logout = calls.mobileLogout(stored, APP_ORIGIN).andExpect(status().isNoContent()).andReturn();
        assertThat(logout.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();

        calls.mobileRefresh(stored, APP_ORIGIN)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:session-revoked"));
    }

    @Test
    void logoutWithoutATokenStillAnswersNoContent() throws Exception {
        calls.mobileLogout(null, APP_ORIGIN).andExpect(status().isNoContent());
    }

    // --- The header is only honoured from the app ------------------------------------------------------------

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "http://localhost:4200", "https://evil.example", "https://localhost" })
    void theNativeFlowIsRefusedFromAnOriginThatIsNotTheApp(String origin) throws Exception {
        // http://localhost:4200 is the web site; https://localhost is a default app origin missing from
        // ALLOWED_ORIGINS (so from the CORS of the gateway) in these tests.
        calls.mobileLogin(EMAIL, PASSWORD, origin == null ? "" : origin)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.type").value("urn:soukly:problem:forbidden"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        String stored = signIn();
        calls.mobileRefresh(stored, origin).andExpect(status().isForbidden());
        calls.mobileLogout(stored, origin).andExpect(status().isForbidden());
        // Nothing was consumed or revoked.
        calls.mobileRefresh(stored, APP_ORIGIN).andExpect(status().isOk());
    }

    // --- Scenario: web unchanged ----------------------------------------------------------------------------

    @Test
    void aWebLoginStillSetsTheHttpOnlyCookieAndReturnsNoTokenInTheBody() throws Exception {
        MvcResult login = calls.login(EMAIL, PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();

        String cookieToken = SessionCalls.refreshToken(login);
        assertThat(SessionCalls.setCookie(login)).contains("HttpOnly", "Secure", "SameSite=Strict");
        assertThat(login.getResponse().getContentAsString()).doesNotContain(cookieToken);

        // The web site from the app's origin, without the header, is the web flow too.
        MvcResult refresh = calls.refresh(cookieToken, APP_ORIGIN).andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();
        assertThat(SessionCalls.setCookie(refresh)).contains("HttpOnly");
    }

    @Test
    void anotherValueOfTheHeaderIsTheWebFlow() throws Exception {
        MvcResult login = mockMvc.perform(post("/users/login").contentType(MediaType.APPLICATION_JSON)
                .header(SessionCalls.MOBILE_HEADER, "web").header(HttpHeaders.ORIGIN, APP_ORIGIN)
                .content("{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();
        assertThat(SessionCalls.setCookie(login)).contains("HttpOnly");
    }

    private String signIn() throws Exception {
        return SessionCalls.bodyRefreshToken(
                calls.mobileLogin(EMAIL, PASSWORD, APP_ORIGIN).andExpect(status().isOk()).andReturn());
    }
}
