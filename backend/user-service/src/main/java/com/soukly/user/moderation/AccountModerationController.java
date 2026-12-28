package com.soukly.user.moderation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Member page of the admin area (ADM-02): suspend, lift, warn. {@code /users/admin/**} needs the {@code OWNER} role
 * ({@code SecurityConfig}).
 */
@RestController
class AccountModerationController {

    private final AccountModeration moderation;

    AccountModerationController(AccountModeration moderation) {
        this.moderation = moderation;
    }

    @GetMapping("/users/admin/users/{id}")
    ResponseEntity<ModerationResponses.Member> member(@PathVariable UUID id) {
        return ResponseEntity.ok(moderation.member(id));
    }

    @PostMapping("/users/admin/users/{id}/suspend")
    ResponseEntity<ModerationResponses.Member> suspend(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody Suspend body) {
        return ResponseEntity.ok(moderation.suspend(actor(jwt), id, body.duration(), body.reason(),
                body.conversationId()));
    }

    @PostMapping("/users/admin/users/{id}/lift")
    ResponseEntity<ModerationResponses.Member> lift(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.ok(moderation.lift(actor(jwt), id));
    }

    @PostMapping("/users/admin/users/{id}/warn")
    ResponseEntity<ModerationResponses.Member> warn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody(required = false) Warn body) {
        return ResponseEntity.ok(moderation.warn(actor(jwt), id, body == null ? null : body.conversationId()));
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    /** @param conversationId the reported conversation the decision comes from, optional */
    record Suspend(SuspensionDuration duration, String reason, UUID conversationId) {
    }

    record Warn(UUID conversationId) {
    }
}
