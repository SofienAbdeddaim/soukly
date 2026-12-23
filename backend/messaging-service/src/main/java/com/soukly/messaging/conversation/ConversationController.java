package com.soukly.messaging.conversation;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.messaging.web.FieldError;
import com.soukly.messaging.web.InvalidRequestException;

/**
 * Conversations of the caller with the buyers and sellers of listings (CHAT-01), at {@code /api/conversations/**}
 * through the gateway. Every answer is private to the caller and never stored by a cache.
 */
@RestController
@RequestMapping("/conversations")
class ConversationController {

    static final int DEFAULT_INBOX_PAGE = 20;
    static final int DEFAULT_MESSAGE_PAGE = 50;
    static final int MAX_PAGE = 100;

    private final ConversationService conversations;

    ConversationController(ConversationService conversations) {
        this.conversations = conversations;
    }

    /** {@code 201} for a new conversation, {@code 200} when the message joins the one about this listing. */
    @PostMapping
    ResponseEntity<ConversationService.Started> start(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) StartRequest request) {
        if (request == null || request.listingId() == null) {
            throw new InvalidRequestException(List.of(new FieldError("listingId", "listingId.required")));
        }
        ConversationService.Started started = conversations.start(userId(jwt), request.listingId(),
                request.body());
        return ResponseEntity.status(started.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .cacheControl(CacheControl.noStore()).body(started);
    }

    @GetMapping
    ResponseEntity<ConversationService.InboxPage> inbox(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String box, @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String limit) {
        Box parsedBox = Box.parse(box)
                .orElseThrow(() -> new InvalidRequestException(List.of(new FieldError("box", "box.invalid"))));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conversations.inbox(userId(jwt),
                parsedBox, cursor(cursor), limit(limit, DEFAULT_INBOX_PAGE)));
    }

    @GetMapping("/unread-count")
    ResponseEntity<UnreadCount> unreadCount(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new UnreadCount(conversations.unreadConversations(userId(jwt))));
    }

    @GetMapping("/{id}")
    ResponseEntity<ConversationResponse> get(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(conversations.get(userId(jwt), conversationId(id)));
    }

    @GetMapping("/{id}/messages")
    ResponseEntity<ConversationService.MessagePage> messages(@AuthenticationPrincipal Jwt jwt,
            @PathVariable String id, @RequestParam(required = false) String cursor,
            @RequestParam(required = false) String limit) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conversations.messages(userId(jwt),
                conversationId(id), cursor(cursor), limit(limit, DEFAULT_MESSAGE_PAGE)));
    }

    @PostMapping("/{id}/messages")
    ResponseEntity<MessageResponse> send(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @RequestBody(required = false) SendRequest request) {
        MessageResponse message = conversations.send(userId(jwt), conversationId(id),
                request == null ? null : request.body());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(message);
    }

    @PostMapping("/{id}/read")
    ResponseEntity<Void> read(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        conversations.markRead(userId(jwt), conversationId(id));
        return ResponseEntity.noContent().build();
    }

    /** Archives the conversation for the caller (CHAT-05); {@code DELETE} brings it back to the inbox. */
    @PostMapping("/{id}/archive")
    ResponseEntity<ConversationResponse> archive(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return noStore(conversations.archive(userId(jwt), conversationId(id), true));
    }

    @DeleteMapping("/{id}/archive")
    ResponseEntity<ConversationResponse> unarchive(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return noStore(conversations.archive(userId(jwt), conversationId(id), false));
    }

    /** Blocks the other member (CHAT-05); {@code DELETE} lifts the block. */
    @PostMapping("/{id}/block")
    ResponseEntity<ConversationResponse> block(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return noStore(conversations.block(userId(jwt), conversationId(id), true));
    }

    @DeleteMapping("/{id}/block")
    ResponseEntity<ConversationResponse> unblock(@AuthenticationPrincipal Jwt jwt, @PathVariable String id) {
        return noStore(conversations.block(userId(jwt), conversationId(id), false));
    }

    /** Reports the other member to the moderation (CHAT-05), and blocks them when {@code block} is true. */
    @PostMapping("/{id}/report")
    ResponseEntity<ConversationResponse> report(@AuthenticationPrincipal Jwt jwt, @PathVariable String id,
            @RequestBody(required = false) ReportRequest request) {
        ConversationService.ReportReason reason = request == null ? null : reason(request.reason());
        if (reason == null) {
            throw new InvalidRequestException(List.of(new FieldError("reason", "reason.invalid")));
        }
        return noStore(conversations.report(userId(jwt), conversationId(id), reason,
                Boolean.TRUE.equals(request.block())));
    }

    private static ResponseEntity<ConversationResponse> noStore(ConversationResponse conversation) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(conversation);
    }

    private static ConversationService.ReportReason reason(String value) {
        if (value == null) {
            return null;
        }
        try {
            return ConversationService.ReportReason.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    private static UUID conversationId(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new ConversationNotFoundException();
        }
    }

    private static Long cursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(cursor);
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException e) {
            // answered below
        }
        throw new InvalidRequestException(List.of(new FieldError("cursor", "cursor.invalid")));
    }

    private static int limit(String limit, int defaultValue) {
        if (limit == null || limit.isBlank()) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(limit);
            if (value >= 1 && value <= MAX_PAGE) {
                return value;
            }
        } catch (NumberFormatException e) {
            // answered below
        }
        throw new InvalidRequestException(List.of(new FieldError("limit", "limit.invalid")));
    }

    /** @param body first message to the seller */
    record StartRequest(UUID listingId, String body) {
    }

    record SendRequest(String body) {
    }

    /** @param reason {@code SPAM}, {@code SCAM}, {@code ABUSE} or {@code OTHER}; @param block also block the member */
    record ReportRequest(String reason, Boolean block) {
    }

    /** @param conversations conversations with at least one message the caller has not read */
    record UnreadCount(int conversations) {
    }
}
