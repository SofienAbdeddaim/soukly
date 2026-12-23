import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ConversationsApi } from './conversations-api';

describe('ConversationsApi', () => {
  let api: ConversationsApi;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(ConversationsApi);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('calls the endpoints of messaging-service through the gateway', async () => {
    const start = api.start('l1', 'Bonjour');
    const post = http.expectOne('/api/conversations');
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toEqual({ listingId: 'l1', body: 'Bonjour' });
    post.flush({ created: true });
    await start;

    void api.inbox('selling', '42');
    http
      .expectOne('/api/conversations?box=selling&cursor=42')
      .flush({ items: [], nextCursor: null });
    void api.messages('c1');
    http.expectOne('/api/conversations/c1/messages').flush({ items: [], nextCursor: null });
    void api.messages('c1', '7');
    http
      .expectOne('/api/conversations/c1/messages?cursor=7')
      .flush({ items: [], nextCursor: null });
    void api.send('c1', 'Oui');
    expect(http.expectOne('/api/conversations/c1/messages').request.body).toEqual({ body: 'Oui' });
    void api.markRead('c1');
    expect(http.expectOne('/api/conversations/c1/read').request.method).toBe('POST');
    const count = api.unreadCount();
    http.expectOne('/api/conversations/unread-count').flush({ conversations: 3 });
    expect(await count).toBe(3);
  });

  it('archives, blocks and reports a conversation (CHAT-05)', () => {
    void api.archive('c1', true);
    expect(http.expectOne('/api/conversations/c1/archive').request.method).toBe('POST');
    void api.archive('c1', false);
    expect(http.expectOne('/api/conversations/c1/archive').request.method).toBe('DELETE');
    void api.block('c1', true);
    expect(http.expectOne('/api/conversations/c1/block').request.method).toBe('POST');
    void api.block('c1', false);
    expect(http.expectOne('/api/conversations/c1/block').request.method).toBe('DELETE');
    void api.report('c1', 'SCAM', true);
    const report = http.expectOne('/api/conversations/c1/report');
    expect(report.request.body).toEqual({ reason: 'SCAM', block: true });
  });
});
