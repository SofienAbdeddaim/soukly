package com.soukly.user.contact;

/**
 * Body of {@code POST /users/contact}. Every field may be missing; {@link ContactService} checks them.
 *
 * @param website  hidden field of the form, left empty by people: a filled one is a robot
 * @param language language of the page, for the owners ({@code fr}, {@code ar}, {@code en})
 */
record ContactRequest(String name, String email, String topic, String message, String language, String website) {

    @Override
    public String toString() {
        return "ContactRequest[topic=" + topic + "]";
    }
}
