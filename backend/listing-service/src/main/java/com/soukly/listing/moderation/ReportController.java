package com.soukly.listing.moderation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code POST /listings/{id}/reports} (ADM-01), {@code POST /api/listings/{id}/reports} at the gateway: a member
 * reports a listing of someone else that is online. {@code 204}, the same answer for a first report and a new one.
 */
@RestController
class ReportController {

    private final ModerationService moderation;

    ReportController(ModerationService moderation) {
        this.moderation = moderation;
    }

    @PostMapping("/listings/{id}/reports")
    ResponseEntity<Void> report(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @RequestBody ReportRequest body) {
        UUID listingId = ModerationController.listingId(id);
        ModerationInput.Checked input = ModerationInput.check(body == null ? null : body.reason(),
                body == null ? null : body.comment(), "comment");
        moderation.report(UUID.fromString(jwt.getSubject()), listingId, input.reason(), input.text());
        return ResponseEntity.noContent().build();
    }

    /**
     * @param reason  {@code SCAM}, {@code FORBIDDEN}, {@code WRONG_CATEGORY}, {@code DUPLICATE}, {@code SOLD} or
     *                {@code OTHER}
     * @param comment optional, 500 characters at most
     */
    record ReportRequest(String reason, String comment) {
    }
}
