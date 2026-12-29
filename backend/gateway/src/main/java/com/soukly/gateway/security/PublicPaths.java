package com.soukly.gateway.security;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.server.util.matcher.AndServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.NegatedServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.OrServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;

/**
 * Explicit whitelist of the requests that need no JWT. Every other request requires a valid token.
 *
 * <p>This is the single place to change the access policy. AUTH-01 fixed the registration paths ({@code register},
 * {@code verify-email}, {@code verify-email/resend}); AUTH-02 the session paths ({@code login}, {@code refresh} and
 * {@code logout}, which rely on the refresh cookie, not on a JWT); CAT-01 added the read-only referentials
 * (categories and locations); ANN-05 keeps {@code GET /api/listings/mine} protected; AUTH-05 added the confirmation of a
 * new address ({@code email/confirm}, opened from an email, maybe on another device), while every
 * {@code /api/users/me/**} path needs a token. A view of a listing page ({@code POST /api/listings/{id}/views}) is
 * counted for anyone, and so is a visit ping of the owner dashboard ({@code POST /api/traffic/pings}); its figures
 * ({@code GET /api/listings/admin/**} included) need a token. PRO-01 added the shop pages of the pros
 * ({@code GET /api/users/pros/{slug}}) and the check of an invite link ({@code GET /api/users/pro-invites/{code}}). VER-01
 * added the WhatsApp Cloud API webhook ({@code GET} and {@code POST /api/users/whatsapp/webhook}), which user-service
 * checks with the verify token and the signature of Meta. The JWKS of user-service is never routed: the gateway reads it
 * internally.
 */
public final class PublicPaths {

    /**
     * Under a public pattern, yet protected: the listings of the caller (ANN-05) look like the reading of a listing, and
     * so do the figures of the owner dashboard.
     */
    private static final ServerWebExchangeMatcher PROTECTED = ServerWebExchangeMatchers.pathMatchers(HttpMethod.GET,
            "/api/listings/mine", "/api/listings/admin/**");

    public static final ServerWebExchangeMatcher MATCHER = new AndServerWebExchangeMatcher(
            new NegatedServerWebExchangeMatcher(PROTECTED), new OrServerWebExchangeMatcher(
            ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST,
                    "/api/users/register",
                    "/api/users/login",
                    "/api/users/refresh",
                    "/api/users/logout",
                    "/api/users/verify-email",
                    "/api/users/verify-email/resend",
                    "/api/users/password/**",
                    "/api/users/email/confirm",
                    "/api/users/contact",
                    "/api/users/whatsapp/webhook",
                    "/api/listings/*/views",
                    "/api/traffic/pings"),
            ServerWebExchangeMatchers.pathMatchers(HttpMethod.GET,
                    "/api/listings/**",
                    "/api/users/pros/*",
                    "/api/users/pro-invites/*",
                    "/api/users/whatsapp/webhook",
                    "/api/categories/**",
                    "/api/locations/**",
                    "/api/actuator/info",
                    "/actuator/health")));

    private PublicPaths() {
    }
}
