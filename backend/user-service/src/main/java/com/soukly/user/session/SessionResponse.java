package com.soukly.user.session;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Body of a successful login or refresh. For the web site the refresh token is never part of it: it travels in the
 * cookie only. For the mobile app (MOB-03), and only for it, {@code refreshToken} carries it instead of a cookie.
 *
 * @param expiresIn validity of the access token in seconds
 * @param firstLogin {@code true} on the first login of the account (the front end then offers the welcome screen),
 *            always {@code false} on a refresh
 * @param refreshToken the new refresh token for the mobile app; absent from the JSON for the web site
 */
public record SessionResponse(String accessToken, String tokenType, long expiresIn, User user, boolean firstLogin,
        @JsonInclude(JsonInclude.Include.NON_NULL) String refreshToken) {

    /**
     * Minimal profile for the front end; {@code preferredLanguage} is {@code fr}, {@code ar} or {@code en};
     * {@code owner} is {@code true} for an owner of Soukly, who sees the owner dashboard.
     */
    public record User(UUID id, String displayName, String preferredLanguage, boolean owner) {
    }

    /** For the web site: no refresh token in the body. */
    static SessionResponse of(Session session) {
        return of(session, null);
    }

    /** For the mobile app: the refresh token in the body, as no cookie is set. */
    static SessionResponse forMobile(Session session) {
        return of(session, session.refreshToken());
    }

    private static SessionResponse of(Session session, String refreshToken) {
        return new SessionResponse(session.accessToken().value(), "Bearer", session.accessToken().expiresIn(),
                new User(session.user().id(), session.user().displayName(),
                        session.user().preferredLanguage().code(), session.owner()),
                session.firstLogin(), refreshToken);
    }

    @Override
    public String toString() {
        return "SessionResponse[userId=" + user.id() + "]";
    }
}
