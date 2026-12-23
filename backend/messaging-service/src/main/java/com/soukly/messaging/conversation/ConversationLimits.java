package com.soukly.messaging.conversation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.soukly.messaging.MessagingProperties;

/**
 * Limits against spam, over moving windows (CHAT-01): conversations a member starts per 24 hours and messages a member
 * sends per hour. Called inside the transaction of the request, after {@link ConversationRepository#lockMember}.
 */
@Component
class ConversationLimits {

    static final Duration CONVERSATION_WINDOW = Duration.ofHours(24);
    static final Duration MESSAGE_WINDOW = Duration.ofHours(1);

    private final ConversationRepository repository;
    private final MessagingProperties.Limits limits;
    private final Clock clock;

    ConversationLimits(ConversationRepository repository, MessagingProperties properties, Clock clock) {
        this.repository = repository;
        this.limits = properties.limits();
        this.clock = clock;
    }

    /** @throws LimitReachedException the member started {@code newConversationsPerDay} conversations in 24 hours */
    void checkNewConversation(UUID buyerId) {
        Instant now = clock.instant();
        check(repository.startedSince(buyerId, now.minus(CONVERSATION_WINDOW)), limits.newConversationsPerDay(),
                CONVERSATION_WINDOW, now, LimitReachedException.Kind.CONVERSATIONS);
    }

    /** @throws LimitReachedException the member sent {@code messagesPerHour} messages in the last hour */
    void checkMessage(UUID senderId) {
        Instant now = clock.instant();
        check(repository.sentSince(senderId, now.minus(MESSAGE_WINDOW)), limits.messagesPerHour(), MESSAGE_WINDOW,
                now, LimitReachedException.Kind.MESSAGES);
    }

    /** {@code times} oldest first: the request is allowed again when enough of them leave the window. */
    private static void check(List<Instant> times, int max, Duration window, Instant now,
            LimitReachedException.Kind kind) {
        if (times.size() < max) {
            return;
        }
        Instant freedAt = times.get(times.size() - max).plus(window);
        long seconds = Math.max(1, Duration.between(now, freedAt).toSeconds() + 1);
        throw new LimitReachedException(kind, Duration.ofSeconds(seconds));
    }
}
