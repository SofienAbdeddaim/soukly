import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi, problem, session } from './support/fake-api';
import { fakeListingApi } from './support/fake-listing-api';
import { fakeSearchApi } from './support/fake-search-api';

/**
 * Chat reports and account suspension (ADM-02) with a faked back end: the owner of Soukly reads the
 * last messages of a reported conversation and suspends the member, a suspended member sees until
 * when at the login, and a visitor writes through the contact form.
 */
const CONVERSATION = '11111111-1111-4111-8111-111111111111';
const SAMI = '22222222-2222-4222-8222-222222222222';
const BUYER = '33333333-3333-4333-8333-333333333333';
const PASSWORD = 'correct-horse-battery';

const QUEUE = {
  members: [
    {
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
    },
  ],
};

const DETAIL = {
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
      body: 'Bonjour, elle est toujours dispo ?',
      sentAt: '2026-12-27T09:00:00Z',
    },
    {
      id: 'm2',
      senderId: SAMI,
      body: 'Oui. Envoyez 300 DT par mandat pour la réserver, sinon je la vends demain.',
      sentAt: '2026-12-27T09:05:00Z',
    },
    {
      id: 'm3',
      senderId: BUYER,
      body: 'Je préfère la voir avant de payer.',
      sentAt: '2026-12-27T09:07:00Z',
    },
  ],
  messageCount: 3,
};

async function fakeOwner(page: Page) {
  await fakeAccountApi(page, { signedIn: true });
  await page.route('**/api/users/refresh', (route) => {
    const body = session();
    return route.fulfill({ json: { ...body, user: { ...body.user, owner: true } } });
  });
  const calls: { path: string; body: unknown }[] = [];
  let suspended = false;
  await page.route('**/api/listings/admin/reports?status=*', (route) =>
    route.fulfill({ json: { items: [], openCount: 3 } }),
  );
  await page.route('**/api/conversations/admin/reports', (route) =>
    route.fulfill({ json: suspended ? { members: [] } : QUEUE }),
  );
  await page.route(`**/api/conversations/admin/reports/${CONVERSATION}`, (route) =>
    route.fulfill({ json: DETAIL }),
  );
  await page.route(`**/api/users/admin/users/${SAMI}/*`, (route) => {
    const request = route.request();
    calls.push({ path: new URL(request.url()).pathname, body: request.postDataJSON() });
    suspended = true;
    return route.fulfill({
      json: {
        id: SAMI,
        displayName: 'Sami B.',
        email: 'sami@example.tn',
        phone: null,
        phoneVerified: false,
        memberSince: '2026-03-01T10:00:00Z',
        owner: false,
        suspension: {
          since: '2026-12-28T10:00:00Z',
          until: '2027-01-27T10:00:00Z',
          reason: 'Arnaque',
        },
        history: [],
      },
    });
  });
  return calls;
}

test.describe('reported conversations, desktop (1280px)', () => {
  test.use({ viewport: { width: 1280, height: 900 } });

  test('the owner reads the last messages and suspends the member for 30 days', async ({
    page,
  }) => {
    const calls = await fakeOwner(page);
    await page.goto('/fr/account/admin');

    await page.getByTestId('admin-tab-conversations').click();
    await expect(page).toHaveURL('/fr/account/admin/conversations');
    await expect(page.getByTestId('admin-chat-count')).toHaveText('1');
    await page.getByTestId('chat-row').click();

    const detail = page.getByTestId('chat-detail');
    await expect(detail.getByTestId('chat-scope')).toContainText(
      '3 derniers messages de cette conversation seulement',
    );
    await expect(detail.getByTestId('chat-message').nth(1)).toContainText('Vendeur (signalé)');
    await expectNoSeriousA11yViolations(page);

    await detail.getByTestId('chat-suspend').click();
    await expect(detail.getByTestId('suspend-confirm')).toHaveText('Suspendre 30 jours');
    await detail.getByTestId('suspend-reason').fill('Demande de paiement à l’avance');
    await detail.getByTestId('suspend-confirm').click();

    await expect(page.getByTestId('chat-empty')).toBeVisible();
    expect(calls).toEqual([
      {
        path: `/api/users/admin/users/${SAMI}/suspend`,
        body: {
          duration: 'DAYS_30',
          reason: 'Demande de paiement à l’avance',
          conversationId: CONVERSATION,
        },
      },
    ]);
  });
});

test.describe('reported conversations, Arabic mobile (390px)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('the conversation reads right to left, each message with its side', async ({ page }) => {
    await fakeOwner(page);
    await page.goto('/ar/account/admin/conversations');

    await page.getByTestId('chat-row').click();
    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByTestId('chat-message').first()).toContainText('المشتري');
    await expectNoSeriousA11yViolations(page);
  });
});

test.describe('a suspended member', () => {
  test('sees until when at the login, and the way to ask', async ({ page }) => {
    await fakeAccountApi(page, {
      logins: {
        [PASSWORD]: {
          status: 403,
          body: { ...problem('account-suspended', 403), suspendedUntil: '2027-01-24T10:00:00Z' },
        },
      },
    });
    await page.goto('/fr/account/login');
    await page.getByLabel('Email').fill('sami@example.tn');
    await page.getByRole('textbox', { name: 'Mot de passe', exact: true }).fill(PASSWORD);
    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page.getByTestId('login-error')).toHaveText(
      'Votre compte est suspendu jusqu’au 24 janvier 2027.',
    );
    await page.getByTestId('login-contact').click();
    await expect(page).toHaveURL('/fr/contact');
  });
});

test.describe('contact form', () => {
  test('a visitor writes from the footer and the message is sent', async ({ page }) => {
    await fakeAccountApi(page);
    await fakeListingApi(page);
    await fakeSearchApi(page);
    const sent: unknown[] = [];
    await page.route('**/api/users/contact', (route) => {
      sent.push(route.request().postDataJSON());
      return route.fulfill({ status: 204 });
    });
    await page.goto('/fr');

    await page.getByTestId('footer-contact').click();
    await expect(page).toHaveURL('/fr/contact');
    await page.getByLabel('Votre nom').fill('Leila');
    await page.getByLabel('Votre e-mail').fill('leila@example.tn');
    await page.getByLabel('Sujet').selectOption('PRO');
    await page.getByLabel('Votre message').fill('Comment ouvrir une boutique pro sur Soukly ?');
    await expectNoSeriousA11yViolations(page);
    await page.getByTestId('contact-submit').click();

    await expect(page.getByTestId('contact-sent')).toContainText('leila@example.tn');
    expect(sent).toEqual([
      {
        name: 'Leila',
        email: 'leila@example.tn',
        topic: 'PRO',
        message: 'Comment ouvrir une boutique pro sur Soukly ?',
        language: 'fr',
        website: '',
      },
    ]);
  });
});
