package com.soukly.messaging.moderation;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.messaging.conversation.ConversationNotFoundException;

/**
 * The "Conversations" tab of the admin area (ADM-02): {@code /conversations/admin/**} needs the {@code OWNER} role
 * ({@code SecurityConfig}). Suspending is done in user-service ({@code POST /users/admin/users/{id}/suspend}), whose
 * {@code user.suspended} closes the open reports of the member here.
 */
@RestController
class ReportModerationController {

    private final ReportModeration moderation;

    ReportModerationController(ReportModeration moderation) {
        this.moderation = moderation;
    }

    @GetMapping("/conversations/admin/reports")
    ResponseEntity<ReportModerationResponses.Queue> queue() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(moderation.queue());
    }

    @GetMapping("/conversations/admin/reports/{conversationId}")
    ResponseEntity<ReportModerationResponses.Detail> detail(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String conversationId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(moderation.detail(actor(jwt), id(conversationId)));
    }

    @PostMapping("/conversations/admin/reports/{conversationId}/dismiss")
    ResponseEntity<Void> dismiss(@AuthenticationPrincipal Jwt jwt, @PathVariable String conversationId) {
        moderation.dismiss(actor(jwt), id(conversationId));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/conversations/admin/reports/{conversationId}/warned")
    ResponseEntity<Void> warned(@AuthenticationPrincipal Jwt jwt, @PathVariable String conversationId) {
        moderation.warned(actor(jwt), id(conversationId));
        return ResponseEntity.noContent().build();
    }

    private static UUID actor(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static UUID id(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new ConversationNotFoundException();
        }
    }
}
