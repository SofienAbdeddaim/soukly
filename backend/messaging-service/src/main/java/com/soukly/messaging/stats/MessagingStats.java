package com.soukly.messaging.stats;

/**
 * Figures of messaging-service for the owner dashboard, over the asked period.
 *
 * @param period                {@code today}, {@code 7d}, {@code 30d} or {@code all}
 * @param conversations         conversations started in the period
 * @param previousConversations conversations started in the period of the same length just before; {@code null} for
 *                              all time
 * @param messages              messages sent in the period
 * @param reports               conversations reported in the period
 * @param totalReports          conversations reported since the start, to review
 */
public record MessagingStats(String period, long conversations, Long previousConversations, long messages,
        long reports, long totalReports) {
}
