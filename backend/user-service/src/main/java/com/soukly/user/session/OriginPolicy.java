package com.soukly.user.session;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import com.soukly.common.web.SouklyHeaders;

import jakarta.servlet.http.HttpServletRequest;

/**
 * CSRF protection of the endpoints that read the refresh cookie, on top of {@code SameSite=Strict}: the
 * {@code Origin} header must be one of the allowed origins. Browsers send it on every {@code POST}, so a missing
 * header is refused too.
 * <p>
 * Also tells the mobile app (MOB-03) from the web site: {@code X-Soukly-Client: mobile} switches a session endpoint
 * to the native flow (refresh token in the JSON bodies, never in a cookie), only from an origin of the app.
 */
@Component
public class OriginPolicy {

    private final Set<String> allowedOrigins;
    private final Set<String> mobileOrigins;

    OriginPolicy(SessionProperties properties) {
        List<String> origins = properties.allowedOrigins();
        if (origins == null || origins.isEmpty() || origins.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalStateException("ALLOWED_ORIGINS must list exact origins, never '*'");
        }
        List<String> mobile = properties.mobileOrigins() == null ? List.of() : properties.mobileOrigins();
        if (mobile.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalStateException("MOBILE_APP_ORIGINS must list exact origins, never '*'");
        }
        this.allowedOrigins = normalized(origins);
        // An app origin missing from ALLOWED_ORIGINS (and so from the CORS of the gateway) gets no native flow.
        this.mobileOrigins = normalized(mobile).stream().filter(allowedOrigins::contains)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** @throws ForbiddenOriginException when the request does not come from an allowed origin */
    public void check(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !allowedOrigins.contains(normalize(origin))) {
            throw new ForbiddenOriginException();
        }
    }

    /**
     * {@code true} when the request asks for the native flow of the mobile app, which then passed the origin check.
     * Any other value of {@code X-Soukly-Client}, or none, is the web flow.
     *
     * @throws ForbiddenOriginException when it asks for the native flow from an origin that is not the app's
     */
    public boolean mobileClient(HttpServletRequest request) {
        if (!SouklyHeaders.MOBILE_CLIENT.equalsIgnoreCase(request.getHeader(SouklyHeaders.CLIENT))) {
            return false;
        }
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !mobileOrigins.contains(normalize(origin))) {
            throw new ForbiddenOriginException();
        }
        return true;
    }

    private static Set<String> normalized(List<String> origins) {
        return origins.stream().map(OriginPolicy::normalize).collect(Collectors.toUnmodifiableSet());
    }

    private static String normalize(String origin) {
        return origin.strip().replaceAll("/+$", "");
    }
}
