import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi, session } from './support/fake-api';
import { fakeDetailApi, PUBLIC_ID } from './support/fake-detail-api';
import { fakeListingApi } from './support/fake-listing-api';
import { AMEL_ID, DELETED_ID, fakeMessagingApi, KARIM_ID } from './support/fake-messaging-api';
import { fakeSearchApi } from './support/fake-search-api';

/**
 * The messages of CHAT-04 with a faked back end: account (support/fake-api.ts), listing page
 * (support/fake-detail-api.ts) and conversations (support/fake-messaging-api.ts).
 */
const PASSWORD = 'correct-horse-battery';

async function fakeBackEnd(page: Page, signedIn = true) {
  await fakeAccountApi(page, {
    signedIn,
    logins: { [PASSWORD]: { status: 200, body: session() } },
  });
  await fakeListingApi(page);
  await fakeSearchApi(page);
  await fakeDetailApi(page);
  return fakeMessagingApi(page);
}

test.describe('messages, mobile (390px)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('inbox: the badge, the boxes, then a conversation marked read', async ({ page }) => {
    const api = await fakeBackEnd(page);
    await page.goto('/fr/account/messages');

    const tab = page.getByTestId('bottom-nav-messages');
    await expect(tab).toContainText('Messages');
    await expect(tab).toContainText('2');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Messages');
    const karim = page.getByTestId(`inbox-row-${KARIM_ID}`);
    await expect(karim).toContainText('Karim B.');
    await expect(karim).toContainText('Vous achetez · Peugeot 208 Allure 2019');
    await expect(karim.getByTestId('inbox-row-unread')).toContainText('2');
    await expect(page.getByTestId(`inbox-row-${DELETED_ID}`)).toContainText('Membre supprimé');
    await expectNoSeriousA11yViolations(page);

    await page.getByRole('button', { name: 'Je vends' }).click();
    await expect(page.getByTestId(`inbox-row-${AMEL_ID}`)).toBeVisible();
    await expect(karim).toHaveCount(0);
    await page.getByRole('button', { name: 'Tous' }).click();

    await page.getByTestId(`inbox-row-${KARIM_ID}`).click();
    await expect(page).toHaveURL(`/fr/account/messages/${KARIM_ID}`);
    await expect(page.getByTestId('inbox-rows')).toHaveCount(0);
    await expect(page.getByTestId('conversation-name')).toHaveText('Karim B.');
    await expect(page.getByTestId('conversation-listing')).toContainText(/42\s500\sDT/u);
    await expect(page.getByTestId('conversation-messages')).toContainText('Aujourd’hui');
    await expect(page.getByTestId('message-theirs').last()).toContainText('samedi matin');
    await expect(page.getByTestId('message-sender').first()).toBeVisible();
    await expect(
      page.getByTestId('message-sender').filter({ hasText: 'Karim B.' }),
    ).not.toHaveCount(0);
    await expect(page.getByTestId('conversation-safety')).toContainText(
      'Soukly ne demande jamais de paiement en ligne',
    );
    await expect.poll(() => api.reads).toContain(KARIM_ID);
    await expect(tab).toContainText('1');
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('conversation-back').click();
    await expect(page).toHaveURL('/fr/account/messages');
    await expect(
      page.getByTestId(`inbox-row-${KARIM_ID}`).getByTestId('inbox-row-unread'),
    ).toHaveCount(0);
  });

  test('conversation: send, then the answer and the read receipt arrive live', async ({ page }) => {
    const api = await fakeBackEnd(page);
    await page.goto(`/fr/account/messages/${KARIM_ID}`);

    await page.getByTestId('composer-input').fill('Parfait, samedi 10 h ça vous va ?');
    await page.getByTestId('composer-send').click();
    await expect(page.getByTestId('message-mine').last()).toContainText('samedi 10 h');
    await expect(page.getByTestId('composer-input')).toHaveValue('');
    expect(api.sent.at(-1)).toEqual({
      conversationId: KARIM_ID,
      body: 'Parfait, samedi 10 h ça vous va ?',
    });

    // Karim reads it and answers: the server has both, the stream tells the page.
    const answer = {
      id: 'live-1',
      body: 'Oui, à samedi !',
      sentByMe: false,
      sentAt: new Date().toISOString(),
      read: true,
    };
    api.messages[KARIM_ID] = [
      ...api.messages[KARIM_ID].map((message) => ({ ...message, read: true })),
      answer,
    ];
    api.push('read', { conversationId: KARIM_ID });
    api.push('message', { conversationId: KARIM_ID, message: answer, unreadConversations: 1 });
    await expect(page.getByTestId('message-theirs').last()).toContainText('Oui, à samedi !');
    await expect(page.getByTestId('message-read')).toContainText('Lu');
  });

  test('conversation: the message limit keeps the draft and says how long to wait', async ({
    page,
  }) => {
    const api = await fakeBackEnd(page);
    api.limitReached = true;
    await page.goto(`/fr/account/messages/${AMEL_ID}`);

    await page.getByTestId('composer-input').fill('Oui, livraison possible.');
    await page.getByTestId('composer-send').click();
    await expect(page.getByTestId('composer-error')).toContainText('Réessayez dans 10 min');
    await expect(page.getByTestId('composer-input')).toHaveValue('Oui, livraison possible.');
  });

  test('listing page: the message button, the sheet, then the conversation', async ({ page }) => {
    const api = await fakeBackEnd(page);
    await page.goto(`/fr/listings/${PUBLIC_ID}`);

    const bar = page.getByTestId('contact-bar');
    await expect(bar.getByTestId('write-message')).toHaveText('Envoyer un message');
    await expect(bar.getByRole('button', { name: 'Afficher le numéro' })).toBeVisible();
    await bar.getByTestId('write-message').click();

    const sheet = page.getByTestId('write-sheet');
    await expect(sheet.getByRole('heading')).toContainText('Écrire à');
    await expect(sheet.getByRole('heading')).toContainText('Mohamed B.');
    await expect(sheet.getByTestId('write-body')).toHaveValue(
      'Bonjour, est-ce toujours disponible ?',
    );
    await expectNoSeriousA11yViolations(page);
    await sheet.getByTestId('write-quick-meet').click();
    await expect(sheet.getByTestId('write-body')).toHaveValue('Où peut-on se voir ?');
    await sheet.getByTestId('write-send').click();

    await expect(page).toHaveURL(/\/fr\/account\/messages\/c-new-/u);
    await expect(page.getByTestId('conversation-name')).toHaveText('Mohamed B.');
    await expect(page.getByTestId('message-mine')).toContainText('Où peut-on se voir ?');
    expect(api.sent).toEqual([{ conversationId: null, body: 'Où peut-on se voir ?' }]);
  });

  test('listing page: a visitor logs in, then the message sheet opens', async ({ page }) => {
    await fakeBackEnd(page, false);
    await page.goto(`/fr/listings/${PUBLIC_ID}`);

    await expect(page.getByTestId('login-hint')).toHaveText(
      'Connexion requise pour écrire au vendeur ou voir son numéro',
    );
    await page.getByTestId('write-message').click();
    await expect(page).toHaveURL(
      `/fr/account/login?returnUrl=%2Ffr%2Flistings%2F${PUBLIC_ID}%3Fcontact%3Dmessage`,
    );
    await page.getByLabel('Email').fill('amira@example.tn');
    await page.getByRole('textbox', { name: 'Mot de passe', exact: true }).fill(PASSWORD);
    await page.getByRole('button', { name: 'Se connecter' }).click();

    await expect(page).toHaveURL(`/fr/listings/${PUBLIC_ID}`);
    await expect(page.getByTestId('write-sheet')).toBeVisible();
  });

  test('Arabic: the inbox and the conversation read right to left', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto(`/ar/account/messages/${KARIM_ID}`);

    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await expect(page.getByTestId('conversation-safety')).toContainText('التقوا في مكان عام');
    await expect(page.getByTestId('composer-input')).toHaveAttribute('placeholder', 'رسالتك');
    await expectNoSeriousA11yViolations(page);
    await page.getByTestId('conversation-back').click();
    await expect(page.getByTestId(`inbox-row-${KARIM_ID}`)).toContainText('تشتري');
  });

  test('a visitor is sent to the login', async ({ page }) => {
    await fakeBackEnd(page, false);
    await page.goto('/fr/account/messages');
    await expect(page).toHaveURL(/\/fr\/account\/login\?returnUrl=%2Ffr%2Faccount%2Fmessages/u);
  });
});

test.describe('messages, desktop (1280px)', () => {
  test.use({ viewport: { width: 1280, height: 800 } });

  test('two panes: the inbox stays while conversations open', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto('/fr/account/messages');

    await expect(page.getByTestId('header-messages')).toContainText('2');
    await expect(page.getByTestId('messages-none')).toHaveText(
      'Choisissez une conversation pour la lire.',
    );
    await page.getByTestId(`inbox-row-${AMEL_ID}`).click();
    await expect(page.getByTestId('conversation-name')).toHaveText('Amel T.');
    await expect(page.getByTestId(`inbox-row-${AMEL_ID}`)).toHaveAttribute('aria-current', 'page');
    await expect(page.getByTestId('conversation-back')).toHaveCount(0);
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('composer-input').fill('Oui, je livre à Sousse.');
    await page.getByTestId('composer-input').press('Enter');
    await expect(page.getByTestId('message-mine').last()).toContainText('je livre à Sousse');
    await expect(page.getByTestId('inbox-rows').getByRole('link').first()).toContainText(
      'Vous : Oui, je livre à Sousse.',
    );
  });

  test('listing page: write first, the number outlined second', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto(`/fr/listings/${PUBLIC_ID}`);

    const aside = page.locator('aside');
    const buttons = aside.locator('app-contact-panel button');
    await expect(buttons.nth(0)).toHaveText('Envoyer un message');
    await expect(buttons.nth(1)).toHaveText('Afficher le numéro');
  });
});

test.describe('messages, safety (CHAT-05)', () => {
  test.use({ viewport: { width: 390, height: 844 } });

  test('report with a reason blocks the member, then unblock opens the composer', async ({
    page,
  }) => {
    const api = await fakeBackEnd(page);
    await page.goto(`/fr/account/messages/${KARIM_ID}`);

    await page.getByTestId('conversation-menu').click();
    await page.getByTestId('menu-report').click();
    const dialog = page.getByTestId('report-dialog');
    await expect(dialog.getByRole('heading')).toContainText('Signaler');
    await expectNoSeriousA11yViolations(page);
    await dialog.getByLabel('Arnaque ou demande de paiement suspecte').check();
    await expect(dialog.getByTestId('report-block')).toBeChecked();
    await dialog.getByTestId('report-confirm').click();

    await expect(page.getByTestId('conversation-closed')).toContainText(
      'Vous avez bloqué ce membre',
    );
    await expect(page.getByTestId('composer-input')).toHaveCount(0);
    expect(api.reports).toEqual([{ conversationId: KARIM_ID, reason: 'SCAM', block: true }]);

    await page.getByTestId('conversation-unblock').click();
    await expect(page.getByTestId('composer-input')).toBeVisible();
  });

  test('archive: the conversation leaves the inbox for the archived box', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto(`/fr/account/messages/${AMEL_ID}`);

    await page.getByTestId('conversation-menu').click();
    await page.getByTestId('menu-archive').click();
    await expect(page).toHaveURL('/fr/account/messages');
    await expect(page.getByTestId(`inbox-row-${AMEL_ID}`)).toHaveCount(0);

    await page.getByRole('button', { name: 'Archivées' }).click();
    await expect(page.getByTestId(`inbox-row-${AMEL_ID}`)).toBeVisible();
  });

  test('a deleted account: readable, closed, no block in the menu', async ({ page }) => {
    await fakeBackEnd(page);
    await page.goto(`/fr/account/messages/${DELETED_ID}`);

    await expect(page.getByTestId('conversation-name')).toHaveText('Membre supprimé');
    await expect(page.getByTestId('message-mine')).toContainText('Merci, bonne journée.');
    await expect(page.getByTestId('conversation-closed')).toContainText('supprimé son compte');
    await page.getByTestId('conversation-menu').click();
    await expect(page.getByTestId('menu-report')).toBeVisible();
    await expect(page.getByTestId('menu-block')).toHaveCount(0);
  });
});
