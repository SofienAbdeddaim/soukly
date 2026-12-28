package com.soukly.user.contact;

/** Too many messages from this address, or from everybody today: the visitor tries again later. */
public class ContactThrottledException extends RuntimeException {

    public ContactThrottledException() {
        super("Too many messages");
    }
}
