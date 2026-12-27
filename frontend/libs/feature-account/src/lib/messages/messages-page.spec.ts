import { BreakpointObserver } from '@angular/cdk/layout';
import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import {
  ConversationView,
  LiveConversations,
  LiveEvent,
  MessageView,
  UnreadConversations,
} from '@soukly/messaging-data';
import { of, Subject } from 'rxjs';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { MessagesPage } from './messages-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));
/** Text of an element with its spaces collapsed, as it reads on screen. */
const text = (element: Element) => element.textContent?.replace(/\s+/g, ' ') ?? '';

function conversation(id: string, overrides: Partial<ConversationView> = {}): ConversationView {
  return {
    id,
    role: 'BUYER',
    listing: {
      id: `listing-${id}`,
      title: 'Peugeot 208 Allure 2019',
      priceMode: 'FIXED',
      price: 42500,
      currency: 'TND',
      thumbnailUrl: null,
      status: 'ONLINE',
    },
    counterpart: { displayName: 'Karim B.' },
    lastMessage: {
      preview: 'Oui, toujours disponible.',
      sentByMe: false,
      sentAt: new Date().toISOString(),
    },
    unreadCount: 0,
    createdAt: '2026-12-20T10:00:00Z',
    archived: false,
    closed: null,
    blockedByMe: false,
    ...overrides,
  };
}

function message(id: string, overrides: Partial<MessageView> = {}): MessageView {
  return {
    id,
    body: `Message ${id}`,
    sentByMe: false,
    sentAt: new Date().toISOString(),
    read: true,
    ...overrides,
  };
}

describe('MessagesPage', () => {
  let events: Subject<LiveEvent>;
  let unreadReload: ReturnType<typeof vi.fn>;

  async function setup(url: string, { desktop = false, lang = 'fr' as 'fr' | 'ar' } = {}) {
    events = new Subject<LiveEvent>();
    unreadReload = vi.fn(async () => undefined);
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: [
        ...accountTestingProviders([
          {
            path: `${lang}/account/messages`,
            component: MessagesPage,
            children: [
              { path: '', children: [] },
              { path: ':id', children: [] },
            ],
          },
        ]),
        { provide: LiveConversations, useValue: { events } },
        { provide: UnreadConversations, useValue: { reload: unreadReload } },
        {
          provide: BreakpointObserver,
          useValue: { observe: () => of({ matches: desktop, breakpoints: {} }) },
        },
      ],
    });
    TestBed.inject(LocaleService).use(lang);
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(`/${lang}/account/messages${url}`);
    const element = () => harness.routeNativeElement as HTMLElement;
    const query = (testId: string) =>
      element().querySelector(`[data-testid=${testId}]`) as HTMLElement | null;
    const all = (testId: string) => [...element().querySelectorAll(`[data-testid=${testId}]`)];
    const render = async () => {
      await settle();
      await harness.fixture.whenStable();
    };
    return { harness, http, element, query, all, render };
  }

  /** Answers the first page of the inbox. */
  function inbox(http: HttpTestingController, items: ConversationView[], box = 'all') {
    const request = http.expectOne(
      (call) => call.url === '/api/conversations' && call.params.get('box') === box,
    );
    request.flush({ items, nextCursor: null });
  }

  /** Answers the opening of a conversation. */
  function open(http: HttpTestingController, view: ConversationView, messages: MessageView[]) {
    http.expectOne(`/api/conversations/${view.id}`).flush(view);
    http
      .expectOne(`/api/conversations/${view.id}/messages`)
      .flush({ items: messages, nextCursor: null });
  }

  it('lists the conversations with their side, last message and unread count', async () => {
    const { http, query, all, render } = await setup('');
    inbox(http, [
      conversation('c1', { unreadCount: 2 }),
      conversation('c2', {
        role: 'SELLER',
        counterpart: { displayName: null },
        listing: { ...conversation('c2').listing, title: 'Canapé d’angle 5 places' },
        lastMessage: {
          preview: 'Le prix est ferme.',
          sentByMe: true,
          sentAt: '2026-12-12T10:00:00Z',
        },
      }),
    ]);
    await render();

    expect(query('messages-page')?.querySelector('h1')?.textContent).toContain('Messages');
    const [first, second] = all('inbox-rows')[0].querySelectorAll('a');
    expect(first.textContent).toContain('Karim B.');
    expect(first.textContent).toContain('Vous achetez · Peugeot 208 Allure 2019');
    expect(first.querySelector('[data-testid=inbox-row-unread]')?.textContent).toContain('2');
    expect(first.getAttribute('href')).toBe('/fr/account/messages/c1');
    expect(second.textContent).toContain('Membre supprimé');
    expect(second.textContent).toContain('Vous vendez · Canapé d’angle 5 places');
    expect(text(second)).toContain('Vous : Le prix est ferme.');
    expect(query('messages-none')).toBeNull();
    http.verify();
  });

  it('switches to the conversations where the member sells, and says when there are none', async () => {
    const { http, query, element, render } = await setup('');
    inbox(http, [conversation('c1')]);
    await render();

    const selling = [...element().querySelectorAll('[data-testid=inbox-boxes] button')].find(
      (button) => button.textContent?.includes('Je vends'),
    ) as HTMLButtonElement;
    selling.click();
    await render();
    inbox(http, [], 'selling');
    await render();

    expect(selling.getAttribute('aria-pressed')).toBe('true');
    expect(query('inbox-empty')?.textContent).toContain('Aucun acheteur');
  });

  it('opens a conversation alone on mobile and marks it read', async () => {
    const { http, query, all, render } = await setup('/c1');
    const view = conversation('c1', { unreadCount: 1 });
    inbox(http, [view]);
    open(http, view, [
      message('m1', { body: 'Bonjour, est-ce toujours disponible ?', sentByMe: true }),
      message('m2', { body: 'Oui, toujours disponible.' }),
    ]);
    await render();
    http.expectOne({ method: 'POST', url: '/api/conversations/c1/read' }).flush(null);
    await render();

    expect(query('inbox-rows')).toBeNull();
    expect(query('conversation-name')?.textContent).toContain('Karim B.');
    expect(query('conversation-back')?.getAttribute('href')).toBe('/fr/account/messages');
    expect(query('conversation-listing')?.getAttribute('href')).toBe('/fr/listings/listing-c1');
    expect(query('conversation-listing')?.textContent).toMatch(/42\s500\sDT/);
    expect(all('message-mine')).toHaveLength(1);
    expect(all('message-theirs')[0].textContent).toContain('Oui, toujours disponible.');
    expect(query('conversation-messages')?.textContent).toContain('Aujourd’hui');
    expect(query('message-read')?.textContent).toContain('Lu');
    expect(query('conversation-safety')?.textContent).toContain(
      'Soukly ne demande jamais de paiement en ligne',
    );
    expect(unreadReload).toHaveBeenCalled();
    http.verify();
  });

  it('names the sender above each run of messages, with the avatar of the other member', async () => {
    const { http, query, all, render } = await setup('/c1');
    const view = conversation('c1');
    inbox(http, [view]);
    open(http, view, [
      message('m1', { body: 'Bonjour', sentByMe: true }),
      message('m2', { body: 'Toujours disponible ?', sentByMe: true }),
      message('m3', { body: 'Oui.' }),
      message('m4', { body: 'Vous passez quand ?' }),
      message('m5', { body: 'Samedi.', sentByMe: true }),
    ]);
    await render();

    expect(all('message-sender').map((sender) => text(sender).trim())).toEqual([
      'Vous',
      'K Karim B.',
      'Vous',
    ]);
    expect(text(query('conversation-avatar')!).trim()).toBe('K');
    expect(query('conversation-avatar')?.querySelector('img')).toBeNull();
    http.verify();
  });

  it('shows the logo of a pro as their photo', async () => {
    const { http, query, all, render } = await setup('/c1');
    const view = conversation('c1', {
      counterpart: { displayName: 'Auto Sfax', photoUrl: 'https://photos.test/logo.webp' },
    });
    inbox(http, [view]);
    open(http, view, [message('m1', { body: 'Bonjour' })]);
    await render();

    expect(query('conversation-avatar')?.querySelector('img')?.getAttribute('src')).toBe(
      'https://photos.test/logo.webp',
    );
    expect(all('message-sender')[0].querySelector('img')).not.toBeNull();
    expect(text(all('message-sender')[0]).trim()).toBe('Auto Sfax');
    http.verify();
  });

  it('shows the inbox and the open conversation side by side on desktop', async () => {
    const { http, query, all, render } = await setup('', { desktop: true });
    inbox(http, [
      conversation('c1'),
      conversation('c2', { counterpart: { displayName: 'Amel T.' } }),
    ]);
    await render();
    expect(query('messages-none')?.textContent).toContain('Choisissez une conversation');

    (all('inbox-rows')[0].querySelectorAll('a')[1] as HTMLAnchorElement).click();
    await render();
    open(http, conversation('c2', { counterpart: { displayName: 'Amel T.' } }), [message('m1')]);
    await render();

    expect(query('inbox-rows')).not.toBeNull();
    expect(query('inbox-row-c2')?.getAttribute('aria-current')).toBe('page');
    expect(query('conversation-name')?.textContent).toContain('Amel T.');
    expect(query('conversation-back')).toBeNull();
    http.verify();
  });

  it('sends a message, shows it and moves the conversation to the top of the inbox', async () => {
    const { http, query, all, render } = await setup('/c2', { desktop: true });
    inbox(http, [conversation('c1'), conversation('c2')]);
    open(http, conversation('c2'), [message('m1')]);
    await render();

    const input = query('composer-input') as HTMLTextAreaElement;
    input.value = '  Samedi 10 h ça vous va ?  ';
    input.dispatchEvent(new Event('input'));
    await render();
    (query('composer-send') as HTMLButtonElement).click();
    const send = http.expectOne({ method: 'POST', url: '/api/conversations/c2/messages' });
    expect(send.request.body).toEqual({ body: 'Samedi 10 h ça vous va ?' });
    send.flush(message('m2', { body: 'Samedi 10 h ça vous va ?', sentByMe: true, read: false }));
    await render();

    expect(all('message-mine')[0].textContent).toContain('Samedi 10 h ça vous va ?');
    expect(query('message-read')).toBeNull();
    expect((query('composer-input') as HTMLTextAreaElement).value).toBe('');
    const rows = all('inbox-rows')[0].querySelectorAll('a');
    expect(rows[0].getAttribute('href')).toBe('/fr/account/messages/c2');
    expect(text(rows[0])).toContain('Vous : Samedi 10 h ça vous va ?');

    // The live echo of the same message is not shown twice; the read receipt comes live.
    events.next({
      type: 'message',
      conversationId: 'c2',
      message: message('m2', { body: 'Samedi 10 h ça vous va ?', sentByMe: true, read: false }),
      unreadConversations: 0,
    });
    events.next({ type: 'read', conversationId: 'c2' });
    await render();
    expect(all('message-mine')).toHaveLength(1);
    expect(query('message-read')?.textContent).toContain('Lu');
    http.verify();
  });

  it('keeps the draft and says how long to wait after the message limit', async () => {
    const { http, query, render } = await setup('/c1');
    inbox(http, [conversation('c1')]);
    open(http, conversation('c1'), []);
    await render();

    const input = query('composer-input') as HTMLTextAreaElement;
    input.value = 'Encore une question';
    input.dispatchEvent(new Event('input'));
    await render();
    (query('composer-send') as HTMLButtonElement).click();
    http
      .expectOne({ method: 'POST', url: '/api/conversations/c1/messages' })
      .flush(
        { type: 'urn:soukly:problem:message-limit-reached', status: 429 },
        { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '600' } },
      );
    await render();

    expect(query('composer-error')?.textContent).toContain('Réessayez dans 10 min');
    expect((query('composer-input') as HTMLTextAreaElement).value).toBe('Encore une question');
  });

  it('adds live messages: in the open conversation, marked read; elsewhere, as unread', async () => {
    const { http, query, all, render } = await setup('/c1', { desktop: true });
    inbox(http, [
      conversation('c1'),
      conversation('c2', { counterpart: { displayName: 'Amel T.' } }),
    ]);
    open(http, conversation('c1'), [message('m1')]);
    await render();

    events.next({
      type: 'message',
      conversationId: 'c1',
      message: message('m2', { body: 'Vous pouvez passer samedi.' }),
      unreadConversations: 1,
    });
    await render();
    http.expectOne({ method: 'POST', url: '/api/conversations/c1/read' }).flush(null);
    expect(all('message-theirs').map((item) => item.textContent)).toEqual([
      expect.stringContaining('Message m1'),
      expect.stringContaining('Vous pouvez passer samedi.'),
    ]);
    expect(query('inbox-row-c1')?.querySelector('[data-testid=inbox-row-unread]')).toBeNull();

    events.next({
      type: 'message',
      conversationId: 'c2',
      message: message('m3', { body: 'Vous livrez à Sousse ?' }),
      unreadConversations: 1,
    });
    await render();
    const first = all('inbox-rows')[0].querySelector('a') as HTMLElement;
    expect(first.getAttribute('data-testid')).toBe('inbox-row-c2');
    expect(first.textContent).toContain('Vous livrez à Sousse ?');
    expect(first.querySelector('[data-testid=inbox-row-unread]')?.textContent).toContain('1');
    http.verify();
  });

  it('reloads the inbox and the conversation after a resync', async () => {
    const { http, query, render } = await setup('/c1', { desktop: true });
    inbox(http, [conversation('c1')]);
    open(http, conversation('c1'), [message('m1')]);
    await render();

    events.next({ type: 'resync' });
    await render();
    inbox(http, [conversation('c1')]);
    open(http, conversation('c1'), [
      message('m1'),
      message('m2', { body: 'Manqué pendant la coupure' }),
    ]);
    await render();

    expect(query('conversation-messages')?.textContent).toContain('Manqué pendant la coupure');
    http.verify();
  });

  it('says when the conversation does not exist', async () => {
    const { http, query, render } = await setup('/unknown');
    inbox(http, []);
    http
      .expectOne('/api/conversations/unknown')
      .flush(
        { type: 'urn:soukly:problem:conversation-not-found' },
        { status: 404, statusText: 'Not Found' },
      );
    http
      .expectOne('/api/conversations/unknown/messages')
      .flush({}, { status: 404, statusText: 'Not Found' });
    await render();

    expect(query('conversation-not-found')?.textContent).toContain("n'existe pas");
  });

  it('is translated in Arabic', async () => {
    const { http, query, render } = await setup('/c1', { lang: 'ar' });
    inbox(http, [conversation('c1')]);
    open(http, conversation('c1', { counterpart: { displayName: null } }), [message('m1')]);
    await render();

    expect(query('conversation-name')?.textContent).toContain('عضو محذوف');
    expect(query('conversation-safety')?.textContent).toContain('التقوا في مكان عام');
    expect(query('composer-input')?.getAttribute('placeholder')).toBe('رسالتك');
  });

  describe('safety (CHAT-05)', () => {
    /** Opens the menu of the conversation and picks an item. */
    async function pick(
      query: (testId: string) => HTMLElement | null,
      render: () => Promise<void>,
      item: string,
    ) {
      query('conversation-menu')?.click();
      await render();
      (document.querySelector(`[data-testid=${item}]`) as HTMLElement).click();
      await render();
    }

    afterEach(() =>
      document.querySelectorAll('.cdk-overlay-container').forEach((node) => node.remove()),
    );

    it('blocks the other member: the composer gives way to a banner that unblocks', async () => {
      const { http, query, render } = await setup('/c1', { desktop: true });
      inbox(http, [conversation('c1')]);
      open(http, conversation('c1'), [message('m1')]);
      await render();

      await pick(query, render, 'menu-block');
      http
        .expectOne({ method: 'POST', url: '/api/conversations/c1/block' })
        .flush(conversation('c1', { closed: 'blocked', blockedByMe: true }));
      await render();

      expect(query('composer-input')).toBeNull();
      expect(query('conversation-closed')?.textContent).toContain('Vous avez bloqué ce membre');
      (query('conversation-unblock') as HTMLButtonElement).click();
      http
        .expectOne({ method: 'DELETE', url: '/api/conversations/c1/block' })
        .flush(conversation('c1'));
      await render();
      expect(query('composer-input')).not.toBeNull();
    });

    it('reports the other member with a reason, and blocks them by default', async () => {
      const { http, query, render } = await setup('/c1');
      inbox(http, [conversation('c1')]);
      open(http, conversation('c1'), [message('m1')]);
      await render();

      await pick(query, render, 'menu-report');
      const dialog = document.querySelector('[data-testid=report-dialog]') as HTMLElement;
      expect(dialog.querySelector('h2')?.textContent).toContain('Karim B.');
      const confirm = dialog.querySelector('[data-testid=report-confirm]') as HTMLButtonElement;
      expect(confirm.disabled).toBe(true);
      (dialog.querySelector('[data-testid=report-reason-SCAM]') as HTMLInputElement).click();
      await render();
      confirm.click();
      await render();

      const report = http.expectOne({ method: 'POST', url: '/api/conversations/c1/report' });
      expect(report.request.body).toEqual({ reason: 'SCAM', block: true });
      report.flush(conversation('c1', { closed: 'blocked', blockedByMe: true }));
      await render();
      expect(query('conversation-closed')).not.toBeNull();
    });

    it('archives the conversation and goes back to the inbox, where it left the box', async () => {
      const { http, query, render } = await setup('/c1', { desktop: true });
      inbox(http, [conversation('c1'), conversation('c2')]);
      open(http, conversation('c1'), [message('m1')]);
      await render();

      await pick(query, render, 'menu-archive');
      http
        .expectOne({ method: 'POST', url: '/api/conversations/c1/archive' })
        .flush(conversation('c1', { archived: true }));
      await render();

      expect(query('inbox-row-c1')).toBeNull();
      expect(query('inbox-row-c2')).not.toBeNull();
      expect(query('messages-none')).not.toBeNull();
    });

    it('says why a conversation is closed and keeps it readable', async () => {
      const { http, query, all, render } = await setup('/c1');
      const closed = conversation('c1', { closed: 'listing-removed' });
      inbox(http, [closed]);
      open(http, closed, [message('m1')]);
      await render();

      expect(all('message-theirs')).toHaveLength(1);
      expect(query('composer-input')).toBeNull();
      expect(query('conversation-closed')?.textContent).toContain("n'est plus en ligne");
    });

    it('shows a removed listing in the inbox, and lists the archived conversations', async () => {
      const { http, query, element, render } = await setup('');
      inbox(http, [conversation('c1', { closed: 'listing-removed' })]);
      await render();
      expect(text(query('inbox-row-c1') as HTMLElement)).toContain(
        'Annonce retirée · Peugeot 208 Allure 2019',
      );

      const archived = [...element().querySelectorAll('[data-testid=inbox-boxes] button')].find(
        (button) => button.textContent?.includes('Archivées'),
      ) as HTMLButtonElement;
      archived.click();
      await render();
      inbox(http, [], 'archived');
      await render();
      expect(query('inbox-empty')?.textContent).toContain('Aucune conversation archivée');
    });
  });
});
