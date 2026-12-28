package com.soukly.user.contact;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contact form, exposed by the gateway as {@code POST /api/users/contact} (public, limited per IP by the gateway).
 * Answers 204 once the message is on its way to the owners.
 */
@RestController
class ContactController {

    private final ContactService contact;

    ContactController(ContactService contact) {
        this.contact = contact;
    }

    @PostMapping("/users/contact")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void send(@RequestBody ContactRequest request) {
        contact.send(request);
    }
}
