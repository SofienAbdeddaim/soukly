package com.soukly.user.session;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.user.password.PasswordResetRequest;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Public session endpoints, exposed by the gateway under {@code /api/users/**}. The access token goes in the body.
 * <p>
 * Web site: the refresh token travels in the {@code soukly_rt} cookie only. Mobile app ({@code X-Soukly-Client:
 * mobile} from an origin of the app, MOB-03): no cookie at all; the refresh token is returned in the body and
 * expected in the body of {@code refresh} and {@code logout}, with the same rotation, reuse detection and lifetime.
 */
@RestController
@RequestMapping("/users")
class SessionController {

    private final SessionService sessions;
    private final RefreshCookies cookies;
    private final OriginPolicy origins;

    SessionController(SessionService sessions, RefreshCookies cookies, OriginPolicy origins) {
        this.sessions = sessions;
        this.cookies = cookies;
        this.origins = origins;
    }

    @PostMapping("/login")
    ResponseEntity<SessionResponse> login(HttpServletRequest request, @RequestBody LoginRequest body,
            @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        boolean mobile = origins.mobileClient(request);
        return opened(sessions.login(body, userAgent), mobile);
    }

    @PostMapping("/refresh")
    ResponseEntity<SessionResponse> refresh(HttpServletRequest request,
            @CookieValue(name = RefreshCookies.NAME, required = false) String cookieToken,
            @RequestBody(required = false) NativeTokenRequest body,
            @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        boolean mobile = mobileOrChecked(request);
        return opened(sessions.refresh(presentedToken(mobile, cookieToken, body), userAgent), mobile);
    }

    /** {@code 204} and, for the web site, the cookie deleted, even without a token. */
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest request,
            @CookieValue(name = RefreshCookies.NAME, required = false) String cookieToken,
            @RequestBody(required = false) NativeTokenRequest body) {
        boolean mobile = mobileOrChecked(request);
        sessions.logout(presentedToken(mobile, cookieToken, body));
        if (mobile) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear()).build();
    }

    /** Password reset (AUTH-04): answers like a login, as the response opens a session. */
    @PostMapping("/password/reset")
    ResponseEntity<SessionResponse> resetPassword(HttpServletRequest request,
            @RequestBody PasswordResetRequest body,
            @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        boolean mobile = mobileOrChecked(request);
        return opened(sessions.resetPassword(body.token(), body.newPassword(), userAgent), mobile);
    }

    /** The native flow of the app, else the web flow, whose {@code Origin} must be allowed (CSRF). */
    private boolean mobileOrChecked(HttpServletRequest request) {
        if (origins.mobileClient(request)) {
            return true;
        }
        origins.check(request);
        return false;
    }

    /** The app never uses the cookie, the web site never the body. */
    private static String presentedToken(boolean mobile, String cookieToken, NativeTokenRequest body) {
        if (mobile) {
            return body == null ? null : body.refreshToken();
        }
        return cookieToken;
    }

    private ResponseEntity<SessionResponse> opened(Session session, boolean mobile) {
        ResponseEntity.BodyBuilder response = ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if (mobile) {
            return response.body(SessionResponse.forMobile(session));
        }
        return response.header(HttpHeaders.SET_COOKIE, cookies.create(session.refreshToken()).toString())
                .body(SessionResponse.of(session));
    }
}
