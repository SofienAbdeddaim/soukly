package com.soukly.user.password;

/** Every password hashing slot stayed busy for too long: the request is answered {@code 503} and may be retried. */
public class PasswordHashingBusyException extends RuntimeException {

    public PasswordHashingBusyException() {
        super("Password hashing busy", null, false, false);
    }
}
