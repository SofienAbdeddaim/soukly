/** A message as a member of its conversation sees it (CHAT-01). */
export interface MessageView {
  id: string;
  body: string;
  sentByMe: boolean;
  sentAt: string;
  /** For a message of the member: whether the other side has read it; always true otherwise. */
  read: boolean;
}

/**
 * What `LiveConversations.events` emits (CHAT-02). The first three are the Server-Sent Events of
 * `GET /api/conversations/stream`; `resync` is emitted by the client itself.
 */
export type LiveEvent =
  /** A new message in a conversation of the member, from the other side or from another device. */
  | {
      type: 'message';
      conversationId: string;
      message: MessageView;
      /** Conversations with unread messages, for the badge. */
      unreadConversations: number;
    }
  /** The other side read the conversation: the member's messages show "Read". */
  | { type: 'read'; conversationId: string }
  /** The member read a conversation on another device: the badge changes. */
  | { type: 'unread'; unreadConversations: number }
  /**
   * Events may have been missed (the stream was down, or is replaced by polling): reload what is on
   * screen and the badge.
   */
  | { type: 'resync' };

/** State of the live connection, for a discreet "reconnecting" hint. */
export type LiveStatus = 'off' | 'connecting' | 'live' | 'polling';

/** Side of the member in a conversation. */
export type ConversationRole = 'BUYER' | 'SELLER';

/**
 * Box of the inbox: every conversation, the ones where the member buys, or sells, archived ones
 * aside; or the archived ones (CHAT-05).
 */
export type InboxBox = 'all' | 'buying' | 'selling' | 'archived';

/**
 * Why a conversation takes no more messages (CHAT-05): an account was deleted, one member blocked
 * the other, the listing is no longer online, the other member is suspended (ADM-02). It stays
 * readable.
 */
export type ConversationClosure =
  | 'account-deleted'
  | 'blocked'
  | 'listing-removed'
  // ADM-02: the other member is suspended
  | 'member-unavailable';

/** What a member reports about a conversation (CHAT-05). */
export type ReportReason = 'SPAM' | 'SCAM' | 'ABUSE' | 'OTHER';

/** A conversation as its member sees it (CHAT-01): never the id, email or phone of the other one. */
export interface ConversationView {
  id: string;
  role: ConversationRole;
  /** Copy of the listing taken when the conversation started. */
  listing: {
    id: string;
    title: string;
    priceMode: 'FIXED' | 'ON_QUOTE' | string;
    /** Whole dinars; null "on quote". */
    price: number | null;
    currency: string;
    thumbnailUrl: string | null;
    status: string;
  };
  /**
   * `displayName` null: the account was closed. `photoUrl`: logo of the shop when the other member
   * is a pro, null otherwise (members have no profile photo: the screens show their initial).
   */
  counterpart: { displayName: string | null; photoUrl?: string | null };
  lastMessage: { preview: string; sentByMe: boolean; sentAt: string } | null;
  unreadCount: number;
  createdAt: string;
  /** The member archived it (CHAT-05). */
  archived: boolean;
  /** Why no message can be sent any more; null while open (CHAT-05). */
  closed: ConversationClosure | null;
  /** The member blocked the other one (CHAT-05). */
  blockedByMe: boolean;
}

export interface Page<T> {
  items: T[];
  /** Pass it back to read the next page; null at the end. */
  nextCursor: string | null;
}

/** Answer of `POST /conversations`: the conversation, new or existing, and the message. */
export interface StartedConversation {
  conversation: ConversationView;
  message: MessageView;
  created: boolean;
}
