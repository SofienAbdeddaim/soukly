package com.soukly.user.profile;

/** Bodies of the profile endpoints (AUTH-05). Passwords and tokens are never logged. */
final class ProfileRequests {

    private ProfileRequests() {
    }

    /** {@code refreshToken}: only from the mobile app (MOB-03), which has no refresh cookie. */
    record ChangePassword(String currentPassword, String newPassword, String refreshToken) {

        @Override
        public String toString() {
            return "ChangePassword[]";
        }
    }

    record ChangeEmail(String newEmail, String currentPassword) {

        @Override
        public String toString() {
            return "ChangeEmail[]";
        }
    }

    record ConfirmEmail(String token) {

        @Override
        public String toString() {
            return "ConfirmEmail[]";
        }
    }

    record DeleteAccount(String currentPassword) {

        @Override
        public String toString() {
            return "DeleteAccount[]";
        }
    }
}
