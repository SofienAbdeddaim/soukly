package com.soukly.user.session;

import com.soukly.user.account.UserAccount;
import com.soukly.user.jwt.AccessTokens.AccessToken;

/**
 * An open session: the access token for the body, the refresh token for the cookie only.
 *
 * @param firstLogin {@code true} only for the very first login of the account, never for a refresh
 * @param owner      {@code true} for an owner of Soukly, who sees the owner dashboard
 */
record Session(AccessToken accessToken, UserAccount user, String refreshToken, boolean firstLogin, boolean owner) {

    @Override
    public String toString() {
        return "Session[userId=" + user.id() + "]";
    }
}
