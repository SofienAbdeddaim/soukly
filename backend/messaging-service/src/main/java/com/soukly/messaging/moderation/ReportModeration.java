package com.soukly.messaging.moderation;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.messaging.conversation.ConversationNotFoundException;
import com.soukly.messaging.directory.MemberDirectory;

/**
 * The reported conversations as the owners of Soukly see them (ADM-02). The owner reads the last
 * {@value #SHOWN_MESSAGES} messages of a reported conversation only, never another conversation of the member; every
 * reading is audited. Message contents are never logged.
 */
@Service
public class ReportModeration {

    private static final Logger log = LoggerFactory.getLogger(ReportModeration.class);

    /** Messages of a reported conversation the owner reads, the last ones. */
    public static final int SHOWN_MESSAGES = 30;
    private static final int QUEUE_REPORTS = 1000;

    private final ReportModerationRepository repository;
    private final MemberDirectory members;
    private final Clock clock;

    ReportModeration(ReportModerationRepository repository, MemberDirectory members, Clock clock) {
        this.repository = repository;
        this.members = members;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ReportModerationResponses.Queue queue() {
        Map<UUID, List<ReportModerationRepository.OpenReport>> byMember = repository.openReports(QUEUE_REPORTS)
                .stream()
                .collect(Collectors.groupingBy(ReportModerationRepository.OpenReport::reportedId, LinkedHashMap::new,
                        Collectors.toList()));
        List<ReportModerationResponses.ReportedMember> queue = new ArrayList<>();
        byMember.forEach((memberId, reports) -> {
            Map<UUID, List<ReportModerationRepository.OpenReport>> byConversation = reports.stream()
                    .collect(Collectors.groupingBy(ReportModerationRepository.OpenReport::conversationId,
                            LinkedHashMap::new, Collectors.toList()));
            List<ReportModerationResponses.ReportedConversation> conversations = byConversation.values().stream()
                    .map(list -> {
                        ReportModerationRepository.OpenReport first = list.getFirst();
                        return new ReportModerationResponses.ReportedConversation(first.conversationId(),
                                new ReportModerationResponses.Listing(first.listingId(), first.listingTitle(),
                                        first.listingThumbnailUrl()),
                                reasons(list), first.at());
                    })
                    .toList();
            long reporters = reports.stream().map(ReportModerationRepository.OpenReport::reporterId).distinct()
                    .count();
            queue.add(new ReportModerationResponses.ReportedMember(memberId, name(memberId), reporters,
                    reasons(reports), reports.getFirst().at(), reports.getFirst().suspended(), conversations));
        });
        // Newest report first (the reports are read newest first)
        queue.sort(Comparator.comparing(ReportModerationResponses.ReportedMember::lastReportAt,
                Comparator.reverseOrder()));
        return new ReportModerationResponses.Queue(queue);
    }

    /** The reported conversation; the reading is audited. */
    @Transactional
    public ReportModerationResponses.Detail detail(UUID actorId, UUID conversationId) {
        ReportModerationRepository.ConversationHeader conversation = repository.conversation(conversationId)
                .orElseThrow(ConversationNotFoundException::new);
        List<ReportModerationRepository.Report> reports = repository.reports(conversationId);
        if (reports.isEmpty()) {
            // Only a reported conversation can be read
            throw new ConversationNotFoundException();
        }
        repository.audit(conversationId, actorId, "VIEW", clock.instant());
        log.info("Reported conversation {} read by owner {}", conversationId, actorId);
        UUID reportedId = reports.stream().filter(report -> "OPEN".equals(report.status())).findFirst()
                .orElse(reports.getFirst()).reportedId();
        return new ReportModerationResponses.Detail(conversation.id(),
                new ReportModerationResponses.Listing(conversation.listingId(), conversation.listingTitle(),
                        conversation.listingThumbnailUrl()),
                new ReportModerationResponses.Member(conversation.buyerId(), name(conversation.buyerId())),
                new ReportModerationResponses.Member(conversation.sellerId(), name(conversation.sellerId())),
                reportedId, repository.suspended(reportedId),
                reports.stream().map(report -> new ReportModerationResponses.Report(report.reporterId(),
                        report.reportedId(), report.reason(), report.status(), report.at())).toList(),
                repository.lastMessages(conversationId, SHOWN_MESSAGES).stream()
                        .map(message -> new ReportModerationResponses.Message(message.id(), message.senderId(),
                                message.body(), message.sentAt()))
                        .toList(),
                conversation.messageCount());
    }

    /** "Dismiss": nothing is done, the open reports leave the queue. */
    @Transactional
    public void dismiss(UUID actorId, UUID conversationId) {
        decide(actorId, conversationId, "DISMISSED", "DISMISS");
    }

    /** The member was warned by email (user-service sends it): the open reports leave the queue. */
    @Transactional
    public void warned(UUID actorId, UUID conversationId) {
        decide(actorId, conversationId, "WARNED", "WARN");
    }

    private void decide(UUID actorId, UUID conversationId, String status, String action) {
        Instant now = clock.instant();
        if (repository.decide(conversationId, status, now) == 0) {
            throw new NoOpenReportException();
        }
        repository.audit(conversationId, actorId, action, now);
        log.info("Reports of conversation {} decided {} by owner {}", conversationId, status, actorId);
    }

    private String name(UUID memberId) {
        return members.member(memberId).map(MemberDirectory.Member::displayName).orElse(null);
    }

    private static Map<String, Long> reasons(List<ReportModerationRepository.OpenReport> reports) {
        return reports.stream().collect(Collectors.groupingBy(ReportModerationRepository.OpenReport::reason,
                TreeMap::new, Collectors.counting()));
    }
}
