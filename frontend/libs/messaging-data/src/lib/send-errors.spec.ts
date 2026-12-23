import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { sendErrorOf } from './send-errors';

function problem(slug: string, status: number, retryAfter?: string): HttpErrorResponse {
  return new HttpErrorResponse({
    status,
    error: { type: `urn:soukly:problem:${slug}`, status },
    headers: retryAfter ? new HttpHeaders({ 'Retry-After': retryAfter }) : undefined,
  });
}

describe('sendErrorOf', () => {
  it('gives the minutes to wait after a limit, rounded up', () => {
    expect(sendErrorOf(problem('message-limit-reached', 429, '125'))).toEqual({
      code: 'limit',
      minutes: 3,
    });
    expect(sendErrorOf(problem('conversation-limit-reached', 429))).toEqual({
      code: 'limit',
      minutes: 1,
    });
  });

  it('names the refusals of a new conversation', () => {
    expect(sendErrorOf(problem('listing-not-online', 409))).toEqual({
      code: 'listing-not-online',
    });
    expect(sendErrorOf(problem('own-listing', 409))).toEqual({ code: 'own-listing' });
    expect(sendErrorOf(problem('blocked', 409))).toEqual({ code: 'blocked' });
    expect(sendErrorOf(problem('conversation-closed', 409))).toEqual({
      code: 'conversation-closed',
    });
  });

  it('treats anything else as unexpected', () => {
    expect(sendErrorOf(new HttpErrorResponse({ status: 0 }))).toEqual({ code: 'unexpected' });
    expect(sendErrorOf(new Error('boom'))).toEqual({ code: 'unexpected' });
  });
});
