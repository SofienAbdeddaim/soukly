package com.soukly.user.contact;

/** Nobody receives the messages: {@code OWNER_EMAILS} is empty. */
public class ContactUnavailableException extends RuntimeException {

    public ContactUnavailableException() {
        super("Contact form unavailable");
    }
}
