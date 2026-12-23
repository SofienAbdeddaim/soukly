import { problemCode, retryAfterSeconds } from '@soukly/auth';

/** Longest message accepted by messaging-service, once normalized (CHAT-01). */
export const MESSAGE_MAX_LENGTH = 2000;

/**
 * Why a message could not be sent, for the text under the composer (CHAT-04):
 * - `limit`: too many messages or new conversations, `minutes` before trying again;
 * - `listing-not-online`, `own-listing`: no new conversation on this listing;
 * - `blocked`, `conversation-closed`: no message in this conversation any more (CHAT-05);
 * - `unexpected`: anything else (network, server); the member can try again.
 */
export type SendError =
  | { code: 'limit'; minutes: number }
  | {
      code: 'listing-not-online' | 'own-listing' | 'blocked' | 'conversation-closed' | 'unexpected';
    };

export function sendErrorOf(error: unknown): SendError {
  const code = problemCode(error);
  if (code === 'message-limit-reached' || code === 'conversation-limit-reached') {
    return {
      code: 'limit',
      minutes: Math.max(1, Math.ceil((retryAfterSeconds(error) ?? 60) / 60)),
    };
  }
  if (
    code === 'listing-not-online' ||
    code === 'own-listing' ||
    code === 'blocked' ||
    code === 'conversation-closed'
  ) {
    return { code };
  }
  return { code: 'unexpected' };
}
