package com.soukly.messaging.conversation;

import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soukly.messaging.MessagingProperties;
import com.soukly.messaging.conversation.ConversationRefusedException.Reason;
import com.soukly.messaging.directory.ListingDirectory;
import com.soukly.messaging.directory.ListingSummary;
import com.soukly.messaging.directory.MemberDirectory;

/**
 * Conversations between a buyer and the seller of a listing, and their messages (CHAT-01); archive, block and report
 * (CHAT-05).
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);

    private final ConversationRepository repository;
    private final ConversationLimits limits;
    private final ListingDirectory listings;
    private final MemberDirectory members;
    private final MessagingProperties properties;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ConversationService(ConversationRepository repository, ConversationLimits limits, ListingDirectory listings,
            MemberDirectory members, MessagingProperties properties, ApplicationEventPublisher events, Clock clock) {
        this.repository = repository;
        this.events = events;
        this.limits = limits;
        this.listings = listings;
        this.members = members;
        this.properties = properties;
        this.clock = clock;
    }

    /** @param created false when the buyer already had a conversation about this listing: the message joins it */
    public record Started(ConversationResponse conversation, MessageResponse message, boolean created) {
    }

    /**
     * Writes to the seller of a listing: starts the conversation of {@code buyerId} about it, or adds to the one that
     * exists.
     *
     * @throws ConversationRefusedException unknown listing, own listing, listing not online, a block between the two
     *                                      members, a closed conversation
     * @throws LimitReachedException        too many conversations started or messages sent
     */
    @Transactional
    public Started start(UUID buyerId, UUID listingId, String rawBody) {
        String body = MessageBodies.normalize(rawBody, properties.limits().maxMessageLength());
        ListingSummary listing = listings.summary(listingId)
                .orElseThrow(() -> new ConversationRefusedException(Reason.LISTING_NOT_FOUND));
        if (listing.sellerId().equals(buyerId)) {
            throw new ConversationRefusedException(Reason.OWN_LISTING);
        }
        if (repository.suspended(buyerId)) {
            // An access token issued before the suspension (ADM-02)
            throw new ConversationRefusedException(Reason.CONVERSATION_CLOSED);
        }
        repository.lockMember(buyerId);
        Conversation conversation = repository.findForUpdate(listingId, buyerId).orElse(null);
        boolean created = conversation == null;
        if (created) {
            if (!listing.online()) {
                throw new ConversationRefusedException(Reason.LISTING_NOT_ONLINE);
            }
            if (repository.blockedBetween(buyerId, listing.sellerId())) {
                throw new ConversationRefusedException(Reason.BLOCKED);
            }
            limits.checkNewConversation(buyerId);
            limits.checkMessage(buyerId);
            repository.insert(UUID.randomUUID(), buyerId, listing, clock.instant());
            // Created by this request, or by a concurrent one of the same buyer that held the lock first
            conversation = repository.findForUpdate(listingId, buyerId).orElseThrow();
        } else {
            checkOpen(conversation);
            limits.checkMessage(buyerId);
        }
        Message message = repository.addMessage(conversation, buyerId, body, clock.instant());
        events.publishEvent(new ConversationEvents.MessageAdded(conversation, message));
        return new Started(view(repository.find(conversation.id()).orElseThrow(), buyerId),
                MessageResponse.of(message, buyerId, conversation.lastReadSeqOf(conversation.sellerId())), created);
    }

    /**
     * @throws ConversationNotFoundException unknown, or the caller is not part of it
     * @throws ConversationRefusedException a block between the two members, a closed conversation
     * @throws LimitReachedException         too many messages sent
     */
    @Transactional
    public MessageResponse send(UUID senderId, UUID conversationId, String rawBody) {
        String body = MessageBodies.normalize(rawBody, properties.limits().maxMessageLength());
        repository.lockMember(senderId);
        Conversation conversation = member(repository.findForUpdate(conversationId).orElse(null), senderId);
        checkOpen(conversation);
        limits.checkMessage(senderId);
        Message message = repository.addMessage(conversation, senderId, body, clock.instant());
        events.publishEvent(new ConversationEvents.MessageAdded(conversation, message));
        return MessageResponse.of(message, senderId,
                conversation.lastReadSeqOf(conversation.counterpartOf(senderId)));
    }

    /** One page of the inbox, most recent activity first. */
    public record InboxPage(List<ConversationResponse> items, String nextCursor) {
    }

    @Transactional(readOnly = true)
    public InboxPage inbox(UUID userId, Box box, Long beforeSeq, int limit) {
        List<ConversationRepository.InboxRow> rows = repository.inbox(userId, box, beforeSeq, limit + 1);
        boolean more = rows.size() > limit;
        List<ConversationRepository.InboxRow> page = more ? rows.subList(0, limit) : rows;
        List<ConversationResponse> items = page.stream()
                .map(row -> ConversationResponse.of(row.conversation(), userId,
                        ConversationResponse.Counterpart.of(members.member(row.conversation().counterpartOf(userId))),
                        row.unreadCount()))
                .toList();
        return new InboxPage(items, more ? Long.toString(page.getLast().conversation().lastMessageSeq()) : null);
    }

    /** @throws ConversationNotFoundException unknown, or the caller is not part of it */
    @Transactional(readOnly = true)
    public ConversationResponse get(UUID userId, UUID conversationId) {
        return view(member(repository.find(conversationId).orElse(null), userId), userId);
    }

    /** Messages oldest first, the newest page first; {@code nextCursor} reads the older ones. */
    public record MessagePage(List<MessageResponse> items, String nextCursor) {
    }

    /** @throws ConversationNotFoundException unknown, or the caller is not part of it */
    @Transactional(readOnly = true)
    public MessagePage messages(UUID userId, UUID conversationId, Long beforeSeq, int limit) {
        Conversation conversation = member(repository.find(conversationId).orElse(null), userId);
        List<Message> rows = repository.messages(conversationId, beforeSeq, limit + 1);
        boolean more = rows.size() > limit;
        List<Message> page = more ? rows.subList(0, limit) : rows;
        long counterpartRead = conversation.lastReadSeqOf(conversation.counterpartOf(userId));
        List<MessageResponse> items = page.reversed().stream()
                .map(message -> MessageResponse.of(message, userId, counterpartRead))
                .toList();
        return new MessagePage(items, more ? Long.toString(page.getLast().seq()) : null);
    }

    /**
     * Marks every message of the conversation read by the caller.
     *
     * @throws ConversationNotFoundException unknown, or the caller is not part of it
     */
    @Transactional
    public void markRead(UUID userId, UUID conversationId) {
        Conversation conversation = member(repository.find(conversationId).orElse(null), userId);
        if (repository.markRead(conversationId, conversation.roleOf(userId), conversation.lastMessageSeq())) {
            events.publishEvent(new ConversationEvents.Read(conversation, userId));
        }
    }

    /** Conversations with at least one message the member has not read: the badge of the header. */
    @Transactional(readOnly = true)
    public int unreadConversations(UUID userId) {
        return repository.unreadConversations(userId);
    }

    /**
     * Archives the conversation for the caller, or brings it back ({@code archived} false). A new message brings it
     * back on its own.
     *
     * @throws ConversationNotFoundException unknown, or the caller is not part of it
     */
    @Transactional
    public ConversationResponse archive(UUID userId, UUID conversationId, boolean archived) {
        Conversation conversation = member(repository.find(conversationId).orElse(null), userId);
        repository.setArchived(conversationId, conversation.roleOf(userId), archived);
        return view(repository.find(conversationId).orElseThrow(), userId);
    }

    /**
     * Blocks the other member of the conversation, or lifts the block ({@code blocked} false): no message between them
     * in any conversation while it lasts. The blocked member is not told; their messages are refused.
     *
     * @throws ConversationNotFoundException unknown, or the caller is not part of it
     */
    @Transactional
    public ConversationResponse block(UUID userId, UUID conversationId, boolean blocked) {
        Conversation conversation = member(repository.find(conversationId).orElse(null), userId);
        UUID other = conversation.counterpartOf(userId);
        if (blocked) {
            repository.block(userId, other, clock.instant());
        } else {
            repository.unblock(userId, other);
        }
        return view(repository.find(conversationId).orElseThrow(), userId);
    }

    /** What a member reports about a conversation. */
    public enum ReportReason {
        SPAM, SCAM, ABUSE, OTHER
    }

    /**
     * Reports the other member of the conversation to the moderation; {@code block} also blocks them. One report per
     * member and conversation: a new one replaces the reason.
     *
     * @throws ConversationNotFoundException unknown, or the caller is not part of it
     */
    @Transactional
    public ConversationResponse report(UUID userId, UUID conversationId, ReportReason reason, boolean block) {
        Conversation conversation = member(repository.find(conversationId).orElse(null), userId);
        UUID other = conversation.counterpartOf(userId);
        repository.report(conversationId, userId, other, reason.name(), clock.instant());
        if (block) {
            repository.block(userId, other, clock.instant());
        }
        // Ids only: the moderation reads the conversation itself
        log.info("Conversation {} reported for {}", conversationId, reason);
        return view(repository.find(conversationId).orElseThrow(), userId);
    }

    private static void checkOpen(Conversation conversation) {
        Closure closure = conversation.closure();
        if (closure == Closure.BLOCKED) {
            throw new ConversationRefusedException(Reason.BLOCKED);
        }
        if (closure != null) {
            throw new ConversationRefusedException(Reason.CONVERSATION_CLOSED);
        }
    }

    private ConversationResponse view(Conversation conversation, UUID userId) {
        UUID counterpart = conversation.counterpartOf(userId);
        return ConversationResponse.of(conversation, userId, ConversationResponse.Counterpart.of(members.member(counterpart)),
                repository.unreadMessages(conversation.id(), userId, conversation.lastReadSeqOf(userId)));
    }

    private static Conversation member(Conversation conversation, UUID userId) {
        if (conversation == null || !conversation.hasMember(userId)) {
            throw new ConversationNotFoundException();
        }
        return conversation;
    }
}
