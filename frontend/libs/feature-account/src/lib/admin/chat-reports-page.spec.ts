import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { ChatReportDetail, ReportedMember } from './chat-moderation-api';
import { ChatReportsPage, rowsOf } from './chat-reports-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const text = (element: Element | null | undefined) =>
  element?.textContent?.replace(/\s+/gu, ' ').trim() ?? '';

const CONVERSATION = '11111111-1111-4111-8111-111111111111';
const SAMI = '22222222-2222-4222-8222-222222222222';
const BUYER = '33333333-3333-4333-8333-333333333333';

function member(overrides: Partial<ReportedMember> = {}): ReportedMember {
  return {
    memberId: SAMI,
    displayName: 'Sami B.',
    reporters: 2,
    reasons: { SCAM: 2 },
    lastReportAt: '2026-12-27T10:00:00Z',
    suspended: false,
    conversations: [
      {
        conversationId: CONVERSATION,
        listing: { id: 'listing-1', title: 'Golf 7 TDI 2016', thumbnailUrl: null },
        reasons: { SCAM: 2 },
        lastReportAt: '2026-12-27T10:00:00Z',
      },
    ],
    ...overrides,
  };
}

function detail(): ChatReportDetail {
  return {
    conversationId: CONVERSATION,
    listing: { id: 'listing-1', title: 'Golf 7 TDI 2016', thumbnailUrl: null },
    buyer: { id: BUYER, displayName: 'Leila' },
    seller: { id: SAMI, displayName: 'Sami B.' },
    reportedId: SAMI,
    reportedSuspended: false,
    reports: [
      {
        reporterId: BUYER,
        reportedId: SAMI,
        reason: 'SCAM',
        status: 'OPEN',
        at: '2026-12-27T10:00:00Z',
      },
    ],
    messages: [
      {
        id: 'm1',
        senderId: BUYER,
        body: 'Elle est toujours dispo ?',
        sentAt: '2026-12-27T09:00:00Z',
      },
      {
        id: 'm2',
        senderId: SAMI,
        body: 'Oui, envoyez 300 DT par mandat pour la réserver.',
        sentAt: '2026-12-27T09:05:00Z',
      },
    ],
    messageCount: 42,
  };
}

describe('ChatReportsPage', () => {
  async function setup() {
    TestBed.configureTestingModule({
      imports: [accountI18nTesting('fr')],
      providers: [
        ...accountTestingProviders([
          { path: 'fr/account/admin/conversations', component: ChatReportsPage },
        ]),
      ],
    });
    TestBed.inject(LocaleService).use('fr');
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/fr/account/admin/conversations');
    http.expectOne('/api/conversations/admin/reports').flush({ members: [member()] });
    http.expectOne('/api/listings/admin/reports?status=open').flush({ items: [], openCount: 3 });
    await settle();
    harness.detectChanges();
    const element = harness.routeNativeElement as HTMLElement;
    element.querySelector<HTMLButtonElement>('[data-testid="chat-row"]')!.click();
    http.expectOne(`/api/conversations/admin/reports/${CONVERSATION}`).flush(detail());
    await settle();
    harness.detectChanges();
    return { harness, http, element };
  }

  it('shows the last messages of the reported conversation, each with its side', async () => {
    const { element } = await setup();

    expect(text(element.querySelector('[data-testid="admin-chat-count"]'))).toBe('1');
    expect(text(element.querySelector('[data-testid="chat-scope"]'))).toContain(
      '2 derniers messages de cette conversation seulement (sur 42)',
    );
    const messages = Array.from(element.querySelectorAll('[data-testid="chat-message"]'));
    expect(text(messages[0])).toContain('Acheteur (a signalé)');
    expect(text(messages[1])).toContain('Vendeur (signalé)');
    expect(text(messages[1])).toContain('envoyez 300 DT');
  });

  it('suspends the member for the duration and reason chosen, from this conversation', async () => {
    const { harness, http, element } = await setup();
    element.querySelector<HTMLButtonElement>('[data-testid="chat-suspend"]')!.click();
    harness.detectChanges();
    element.querySelector<HTMLInputElement>('[data-testid="suspend-DAYS_7"]')!.click();
    const reason = element.querySelector<HTMLTextAreaElement>('[data-testid="suspend-reason"]')!;
    reason.value = 'Demande de paiement à l’avance';
    reason.dispatchEvent(new Event('input'));
    harness.detectChanges();
    expect(text(element.querySelector('[data-testid="suspend-confirm"]'))).toBe(
      'Suspendre 7 jours',
    );
    element.querySelector<HTMLFormElement>('[data-testid="suspend-form"]')!.requestSubmit();

    const request = http.expectOne(`/api/users/admin/users/${SAMI}/suspend`);
    expect(request.request.body).toEqual({
      duration: 'DAYS_7',
      reason: 'Demande de paiement à l’avance',
      conversationId: CONVERSATION,
    });
    request.flush({});
    await settle();
    harness.detectChanges();
    expect(element.querySelector('[data-testid="chat-row"]')).toBeNull();
  });

  it('warns by email, then marks the reports as warned', async () => {
    const { harness, http, element } = await setup();
    element.querySelector<HTMLButtonElement>('[data-testid="chat-warn"]')!.click();

    const warn = http.expectOne(`/api/users/admin/users/${SAMI}/warn`);
    expect(warn.request.body).toEqual({ conversationId: CONVERSATION });
    warn.flush({});
    await settle();
    http.expectOne(`/api/conversations/admin/reports/${CONVERSATION}/warned`).flush(null);
    await settle();
    harness.detectChanges();
    expect(element.querySelector('[data-testid="chat-row"]')).toBeNull();
  });

  it('lists one row per conversation, the latest report first', () => {
    const rows = rowsOf([
      member(),
      member({
        memberId: 'other',
        conversations: [
          {
            conversationId: 'later',
            listing: { id: 'l2', title: 'Studio', thumbnailUrl: null },
            reasons: { SPAM: 1, ABUSE: 3 },
            lastReportAt: '2026-12-28T10:00:00Z',
          },
        ],
      }),
    ]);

    expect(rows.map((row) => row.conversationId)).toEqual(['later', CONVERSATION]);
    expect(rows[0].reasons).toEqual([
      { reason: 'ABUSE', count: 3 },
      { reason: 'SPAM', count: 1 },
    ]);
  });
});
