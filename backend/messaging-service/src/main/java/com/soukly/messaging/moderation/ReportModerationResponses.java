package com.soukly.messaging.moderation;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Bodies of the reported conversations endpoints (ADM-02), for the owners only. */
public final class ReportModerationResponses {

    private ReportModerationResponses() {
    }

    /** {@code GET /conversations/admin/reports}: open reports grouped by reported member, latest report first. */
    public record Queue(List<ReportedMember> members) {
    }

    /**
     * @param displayName null when user-service does not know an active account any more
     * @param reporters   distinct members who reported them
     * @param reasons     open reports by reason
     */
    public record ReportedMember(UUID memberId, String displayName, long reporters, Map<String, Long> reasons,
            Instant lastReportAt, boolean suspended, List<ReportedConversation> conversations) {
    }

    public record ReportedConversation(UUID conversationId, Listing listing, Map<String, Long> reasons,
            Instant lastReportAt) {
    }

    public record Listing(UUID id, String title, String thumbnailUrl) {
    }

    /**
     * {@code GET /conversations/admin/reports/{conversationId}}: the conversation as the owner reads it.
     *
     * @param messages      the last {@link ReportModeration#SHOWN_MESSAGES} messages only, oldest first
     * @param messageCount  every message of the conversation, the ones not shown included
     */
    public record Detail(UUID conversationId, Listing listing, Member buyer, Member seller, UUID reportedId,
            boolean reportedSuspended, List<Report> reports, List<Message> messages, long messageCount) {
    }

    /** @param displayName null when user-service does not know an active account any more */
    public record Member(UUID id, String displayName) {
    }

    /** @param status {@code OPEN}, {@code DISMISSED}, {@code WARNED} or {@code SUSPENDED} */
    public record Report(UUID reporterId, UUID reportedId, String reason, String status, Instant at) {
    }

    public record Message(UUID id, UUID senderId, String body, Instant sentAt) {
    }
}
