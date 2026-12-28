package com.soukly.messaging.conversation;

import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.soukly.messaging.directory.MemberDirectory;

/**
 * A conversation as its member sees it in the inbox and above the messages (CHAT-01). The other member is only named:
 * never their id, email or phone number.
 *
 * @param role        side of the caller
 * @param counterpart the other member
 * @param unreadCount messages of the other member the caller has not read
 * @param archived    the caller archived it (CHAT-05)
 * @param closed      why no message can be sent any more ({@code account-deleted}, {@code member-unavailable},
 *                    {@code blocked}, {@code listing-removed}), null while open (CHAT-05, ADM-02)
 * @param blockedByMe the caller blocked the other member, who is never told the opposite (CHAT-05)
 */
public record ConversationResponse(UUID id, Role role, ListingCard listing, Counterpart counterpart,
        LastMessage lastMessage, int unreadCount, Instant createdAt, boolean archived, String closed,
        boolean blockedByMe) {

    static final String CURRENCY = "TND";

    /**
     * Copy of the listing taken when the conversation started.
     *
     * @param price  whole dinars, null "on quote"
     * @param status status of the listing, kept up to date by the listing events (CHAT-05)
     */
    public record ListingCard(UUID id, String title, String priceMode, Long price, String currency, URI thumbnailUrl,
            String status) {
    }

    /**
     * @param displayName null when the account is closed or user-service did not answer
     * @param photoUrl    logo of the shop when the other member is a pro, null otherwise (members have no profile
     *                    photo: the screens show their initial)
     */
    public record Counterpart(String displayName, String photoUrl) {

        static Counterpart of(Optional<MemberDirectory.Member> member) {
            return member.map(m -> new Counterpart(m.displayName(), m.photoUrl())).orElse(new Counterpart(null, null));
        }
    }

    /** @param preview start of the message, on one line */
    public record LastMessage(String preview, boolean sentByMe, Instant sentAt) {
    }

    static ConversationResponse of(Conversation c, UUID userId, Counterpart counterpart, int unreadCount) {
        return new ConversationResponse(c.id(), c.roleOf(userId),
                new ListingCard(c.listingId(), c.listingTitle(), c.listingPriceMode(), c.listingPrice(), CURRENCY,
                        c.listingThumbnailUrl(), c.listingStatus()),
                counterpart,
                c.lastMessageAt() == null ? null
                        : new LastMessage(c.lastMessagePreview(), userId.equals(c.lastSenderId()), c.lastMessageAt()),
                unreadCount, c.createdAt(), c.archivedBy(userId),
                c.closure() == null ? null : c.closure().slug(), c.blockedBy(userId));
    }
}
