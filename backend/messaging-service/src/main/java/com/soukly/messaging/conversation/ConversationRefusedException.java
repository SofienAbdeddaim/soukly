package com.soukly.messaging.conversation;

import org.springframework.http.HttpStatus;

/** A conversation that cannot start, answered with the status and problem type of its {@link Reason}. */
public class ConversationRefusedException extends RuntimeException {

    public enum Reason {
        LISTING_NOT_FOUND(HttpStatus.NOT_FOUND, "listing-not-found", "Listing not found",
                "This listing does not exist."),
        OWN_LISTING(HttpStatus.CONFLICT, "own-listing", "Own listing",
                "This listing is yours: you cannot write to yourself."),
        LISTING_NOT_ONLINE(HttpStatus.CONFLICT, "listing-not-online", "Listing not online",
                "This listing is not online any more: its seller cannot be contacted."),
        BLOCKED(HttpStatus.CONFLICT, "blocked", "Blocked",
                "One of the two members blocked the other: no message can be sent between them."),
        CONVERSATION_CLOSED(HttpStatus.CONFLICT, "conversation-closed", "Conversation closed",
                "This conversation takes no more messages: the listing is no longer online or an account was deleted.");

        private final HttpStatus status;
        private final String slug;
        private final String title;
        private final String detail;

        Reason(HttpStatus status, String slug, String title, String detail) {
            this.status = status;
            this.slug = slug;
            this.title = title;
            this.detail = detail;
        }

        public HttpStatus status() {
            return status;
        }

        public String slug() {
            return slug;
        }

        public String title() {
            return title;
        }

        public String detail() {
            return detail;
        }
    }

    private final Reason reason;

    public ConversationRefusedException(Reason reason) {
        super(reason.title(), null, false, false);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
