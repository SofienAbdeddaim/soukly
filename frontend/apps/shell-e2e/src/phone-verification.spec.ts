import { expect, Page, test } from '@playwright/test';
import { expectNoSeriousA11yViolations } from './support/axe';
import { fakeAccountApi } from './support/fake-api';

/**
 * Verification of the phone number by a one-time code (VER-01), with a faked user-service: the
 * banner of the profile, the code sent by WhatsApp, a wrong code, then the right one.
 */
test.use({ viewport: { width: 390, height: 844 } });

const CODE = '482913';

interface FakePhone {
  verified: boolean;
  sent: unknown[];
  /** Asks for a code to send by WhatsApp message. */
  links: unknown[];
}

/** `whatsappLink`: the free way is on (the Soukly number), with SMS as the only code channel. */
async function fakePhoneApi(
  page: Page,
  options: { whatsappLink?: boolean } = {},
): Promise<FakePhone> {
  const state: FakePhone = { verified: false, sent: [], links: [] };
  let pending: Record<string, unknown> | null = null;
  let link: Record<string, unknown> | null = null;
  const status = () => ({
    available: true,
    channels: options.whatsappLink ? ['SMS'] : ['WHATSAPP', 'SMS'],
    phone: '+21620123456',
    verified: state.verified,
    verifiedAt: state.verified ? '2026-12-28T09:00:00Z' : null,
    pending,
    whatsappNumber: options.whatsappLink ? '21650000000' : null,
    link: state.verified ? null : link,
  });
  await page.route('**/api/users/me/phone/verification/whatsapp', (route) => {
    state.links.push(route.request().postDataJSON());
    link = {
      phone: '+216 •• ••• 456',
      newNumber: false,
      code: 'SK-7KQ2M9',
      expiresAt: new Date(Date.now() + 1_800_000).toISOString(),
    };
    return route.fulfill({ json: status() });
  });
  // After the faked user-service, so that these routes win
  await page.route('**/api/users/me/phone/verification', (route) => {
    if (route.request().method() === 'POST') {
      state.sent.push(route.request().postDataJSON());
      pending = {
        phone: '+216 •• ••• 456',
        newNumber: false,
        channel: 'WHATSAPP',
        expiresAt: new Date(Date.now() + 600_000).toISOString(),
        resendAt: new Date(Date.now() + 60_000).toISOString(),
      };
      return route.fulfill({ status: 202, json: status() });
    }
    return route.fulfill({ json: status() });
  });
  await page.route('**/api/users/me/phone/verification/confirm', (route) => {
    if (route.request().postDataJSON().code !== CODE) {
      return route.fulfill({
        status: 400,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          type: 'urn:soukly:problem:code-invalid',
          status: 400,
          code: 'code-invalid',
          attemptsLeft: 4,
        }),
      });
    }
    state.verified = true;
    pending = null;
    return route.fulfill({ json: status() });
  });
  return state;
}

test.describe('phone verification', () => {
  test('a member verifies the number with the code received on WhatsApp', async ({ page }) => {
    const api = await fakeAccountApi(page, { signedIn: true });
    const phone = await fakePhoneApi(page);
    await page.route('**/api/users/me', (route) =>
      route.request().method() === 'GET'
        ? route.fulfill({ json: { ...api.profile, phoneVerified: phone.verified } })
        : route.fallback(),
    );
    await page.goto('/fr/account/profile');

    await expect(page.getByTestId('phone-banner')).toContainText('Vérifiez votre numéro');
    await expect(page.getByTestId('phone-unverified')).toHaveText('Non vérifié');
    await page.getByTestId('phone-banner-verify').click();
    await expect(page).toHaveURL('/fr/account/phone');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Vérifier mon numéro');
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('phone-send-WHATSAPP').click();
    await expect(page.getByTestId('phone-code-intro')).toContainText('+216 •• ••• 456');
    expect(phone.sent).toEqual([{ channel: 'WHATSAPP' }]);
    await expect(page.getByTestId('phone-code')).toBeFocused();
    await expect(page.getByTestId('phone-resend-wait')).toContainText('Renvoyer le code dans');
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('phone-code').fill('111111');
    await page.getByTestId('phone-confirm').click();
    await expect(page.getByTestId('phone-code-error')).toHaveText(
      'Code incorrect. Encore 4 essai(s).',
    );

    await page.getByTestId('phone-code').fill(CODE);
    await page.getByTestId('phone-confirm').click();
    await expect(page).toHaveURL('/fr/account/profile');
    await expect(page.getByText('Numéro vérifié.')).toBeVisible();
    await expect(page.getByTestId('phone-verified')).toHaveText('Vérifié');
    await expect(page.getByTestId('phone-banner')).toHaveCount(0);
  });

  test('a member verifies the number for free with a WhatsApp message', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    const phone = await fakePhoneApi(page, { whatsappLink: true });
    await page.goto('/fr/account/phone');

    await expect(page.getByTestId('phone-start-whatsapp')).toHaveText(
      'Vérifier avec WhatsApp (gratuit)',
    );
    await expect(page.getByTestId('phone-send-SMS')).toBeVisible();
    await expectNoSeriousA11yViolations(page);

    await page.getByTestId('phone-start-whatsapp').click();
    await expect(page.getByTestId('phone-whatsapp-code')).toHaveText('SK-7KQ2M9');
    expect(phone.links).toEqual([{}]);
    const href = await page.getByTestId('phone-open-whatsapp').getAttribute('href');
    expect(href).toBe(
      'https://wa.me/21650000000?text=' +
        encodeURIComponent('Bonjour Soukly ! Mon code de vérification : SK-7KQ2M9'),
    );
    await expect(page.getByTestId('phone-whatsapp-waiting')).toContainText('En attente');
    await expectNoSeriousA11yViolations(page);

    // The member sent the message from WhatsApp: the page sees it on its next look
    phone.verified = true;
    await expect(page).toHaveURL('/fr/account/profile', { timeout: 10_000 });
    await expect(page.getByText('Numéro vérifié.', { exact: true })).toBeVisible();
  });

  test('the Arabic page keeps the number and the code left to right', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakePhoneApi(page);
    await page.goto('/ar/account/phone');

    await expect(page.locator('html')).toHaveAttribute('dir', 'rtl');
    await page.getByTestId('phone-send-WHATSAPP').click();
    await expect(page.getByTestId('phone-code')).toHaveAttribute('dir', 'ltr');
    await expectNoSeriousA11yViolations(page);
  });

  test('the Arabic WhatsApp step keeps the code left to right', async ({ page }) => {
    await fakeAccountApi(page, { signedIn: true });
    await fakePhoneApi(page, { whatsappLink: true });
    await page.goto('/ar/account/phone');

    await page.getByTestId('phone-start-whatsapp').click();
    await expect(page.getByTestId('phone-whatsapp-code')).toHaveAttribute('dir', 'ltr');
    await expect(page.getByTestId('phone-open-whatsapp')).toHaveText(/فتح واتساب/);
    await expectNoSeriousA11yViolations(page);
  });
});
