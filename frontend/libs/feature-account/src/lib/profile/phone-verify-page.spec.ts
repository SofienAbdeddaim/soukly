import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { LocaleService } from '@soukly/i18n';
import { ToastService } from '@soukly/ui';
import { accountI18nTesting, accountTestingProviders } from '../testing/account-testing';
import { PendingCode, PhoneVerificationStatus, WhatsAppLinkCode } from './phone-verification-api';
import { PhoneVerifyPage } from './phone-verify-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));
const VERIFICATION = '/api/users/me/phone/verification';

const STATUS: PhoneVerificationStatus = {
  available: true,
  channels: ['WHATSAPP', 'SMS'],
  phone: '+21620123456',
  verified: false,
};

function pending(overrides: Partial<PendingCode> = {}): PendingCode {
  return {
    phone: '+216 •• ••• 456',
    newNumber: false,
    channel: 'WHATSAPP',
    expiresAt: new Date(Date.now() + 600_000).toISOString(),
    resendAt: new Date(Date.now() + 60_000).toISOString(),
    ...overrides,
  };
}

function link(overrides: Partial<WhatsAppLinkCode> = {}): WhatsAppLinkCode {
  return {
    phone: '+216 •• ••• 456',
    newNumber: false,
    code: 'SK-7KQ2M9',
    expiresAt: new Date(Date.now() + 1_800_000).toISOString(),
    ...overrides,
  };
}

const WITH_LINK: PhoneVerificationStatus = { ...STATUS, whatsappNumber: '21650000000' };

/** The member comes back from WhatsApp: the page looks at once. */
function comeBack(): void {
  Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
  document.dispatchEvent(new Event('visibilitychange'));
}

describe('PhoneVerifyPage', () => {
  let http: HttpTestingController;

  async function setup(status: PhoneVerificationStatus = STATUS, url = '/fr/account/phone') {
    const lang = url.startsWith('/ar') ? 'ar' : 'fr';
    TestBed.configureTestingModule({
      imports: [accountI18nTesting(lang)],
      providers: accountTestingProviders([
        { path: `${lang}/account/phone`, component: PhoneVerifyPage },
      ]),
    });
    TestBed.inject(LocaleService).use(lang);
    http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    http.expectOne(VERIFICATION).flush(status);
    await render(harness);
    const element = () => harness.routeNativeElement as HTMLElement;
    const byTestId = (id: string) => element().querySelector(`[data-testid=${id}]`) as HTMLElement;
    return { harness, element, byTestId };
  }

  async function render(harness: RouterTestingHarness) {
    await settle();
    await harness.fixture.whenStable();
  }

  async function typeCode(harness: RouterTestingHarness, element: HTMLElement, value: string) {
    const input = element.querySelector('[data-testid=phone-code]') as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
  }

  afterEach(() => http.verify());

  it('sends the code by WhatsApp first, SMS as the other choice', async () => {
    const { harness, byTestId } = await setup();
    expect(byTestId('phone-send-intro').textContent).toContain('20 123 456');
    expect(byTestId('phone-send-WHATSAPP').textContent).toContain('WhatsApp');
    expect(byTestId('phone-send-SMS').textContent).toContain('SMS');

    byTestId('phone-send-WHATSAPP').click();
    const request = http.expectOne(VERIFICATION);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ channel: 'WHATSAPP' });
    request.flush({ ...STATUS, pending: pending() });
    await render(harness);

    expect(byTestId('phone-code-intro').textContent).toContain('+216 •• ••• 456');
    const input = byTestId('phone-code') as HTMLInputElement;
    expect(input.getAttribute('autocomplete')).toBe('one-time-code');
    expect(input.getAttribute('inputmode')).toBe('numeric');
    expect(byTestId('phone-resend-wait').textContent).toMatch(/Renvoyer le code dans \d+ s/);
  });

  it('offers the free WhatsApp message first, then waits for it', async () => {
    const { harness, byTestId } = await setup(WITH_LINK);
    const actions = byTestId('phone-send-intro').parentElement?.querySelectorAll('button') ?? [];
    expect(actions[0].getAttribute('data-testid')).toBe('phone-start-whatsapp');
    expect(actions[0].textContent).toContain('Vérifier avec WhatsApp (gratuit)');
    expect(byTestId('phone-send-SMS')).not.toBeNull();

    byTestId('phone-start-whatsapp').click();
    const request = http.expectOne(`${VERIFICATION}/whatsapp`);
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({});
    request.flush({ ...WITH_LINK, link: link() });
    await render(harness);

    expect(byTestId('phone-whatsapp-code').textContent).toBe('SK-7KQ2M9');
    const open = byTestId('phone-open-whatsapp') as HTMLAnchorElement;
    expect(open.getAttribute('href')).toBe(
      'https://wa.me/21650000000?text=' +
        encodeURIComponent('Bonjour Soukly ! Mon code de vérification : SK-7KQ2M9'),
    );
    expect(open.getAttribute('target')).toBe('_blank');
    expect(byTestId('phone-whatsapp-waiting').getAttribute('role')).toBe('status');
    expect(byTestId('phone-whatsapp-instead-SMS')).not.toBeNull();
  });

  it('goes back to the profile once the WhatsApp message arrived', async () => {
    const { harness } = await setup({ ...WITH_LINK, link: link() });
    const show = vi.spyOn(TestBed.inject(ToastService), 'show');

    comeBack();
    http.expectOne(VERIFICATION).flush({ ...WITH_LINK, link: link() });
    await render(harness);
    expect(TestBed.inject(Router).url).toBe('/fr/account/phone');

    comeBack();
    http.expectOne(VERIFICATION).flush({ ...WITH_LINK, verified: true });
    await render(harness);
    expect(TestBed.inject(Router).url).toBe('/fr/account/profile');
    expect(show).toHaveBeenCalledWith(
      expect.objectContaining({ type: 'success', message: 'Numéro vérifié.' }),
    );
  });

  it('asks for a new WhatsApp code once the code expired', async () => {
    const { harness, byTestId } = await setup({ ...WITH_LINK, link: link() });
    comeBack();
    http.expectOne(VERIFICATION).flush(WITH_LINK);
    await render(harness);
    expect(byTestId('phone-error').textContent).toContain('Ce code a expiré');
    expect(byTestId('phone-start-whatsapp')).not.toBeNull();
  });

  it('falls back to a code by SMS from the WhatsApp step', async () => {
    const { harness, byTestId } = await setup({ ...WITH_LINK, link: link() });
    byTestId('phone-whatsapp-instead-SMS').click();
    const request = http.expectOne(VERIFICATION);
    expect(request.request.body).toEqual({ channel: 'SMS' });
    request.flush({ ...WITH_LINK, link: link(), pending: pending({ channel: 'SMS' }) });
    await render(harness);
    expect(byTestId('phone-code')).not.toBeNull();
  });

  it('asks the new number to send the WhatsApp message on a change of number', async () => {
    const { harness, byTestId } = await setup(
      { ...WITH_LINK, verified: true },
      '/fr/account/phone?number=%2B21698765432',
    );
    byTestId('phone-start-whatsapp').click();
    const request = http.expectOne(`${VERIFICATION}/whatsapp`);
    expect(request.request.body).toEqual({ phone: '+21698765432' });
    request.flush({
      ...WITH_LINK,
      verified: true,
      link: link({ newNumber: true, phone: '+216 •• ••• 432' }),
    });
    await render(harness);
    expect(byTestId('phone-whatsapp-intro').textContent).toContain('+216 •• ••• 432');
  });

  it('checks the code, then goes back to the profile with a toast', async () => {
    const { harness, element, byTestId } = await setup({ ...STATUS, pending: pending() });
    const show = vi.spyOn(TestBed.inject(ToastService), 'show');

    await typeCode(harness, element(), '12a');
    (byTestId('phone-confirm') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    http.expectNone(`${VERIFICATION}/confirm`);
    expect(byTestId('phone-code-error').textContent).toContain('Saisissez les 6 chiffres');

    await typeCode(harness, element(), '123 456');
    expect((byTestId('phone-code') as HTMLInputElement).value).toBe('123456');
    (byTestId('phone-confirm') as HTMLButtonElement).click();
    const request = http.expectOne(`${VERIFICATION}/confirm`);
    expect(request.request.body).toEqual({ code: '123456' });
    request.flush({ ...STATUS, verified: true });
    await render(harness);

    expect(TestBed.inject(Router).url).toBe('/fr/account/profile');
    expect(show).toHaveBeenCalledWith(
      expect.objectContaining({ type: 'success', message: 'Numéro vérifié.' }),
    );
  });

  it('says how many attempts are left, and asks for a new code after the last', async () => {
    const { harness, element, byTestId } = await setup({ ...STATUS, pending: pending() });
    await typeCode(harness, element(), '000000');
    (byTestId('phone-confirm') as HTMLButtonElement).click();
    http
      .expectOne(`${VERIFICATION}/confirm`)
      .flush(
        { type: 'urn:soukly:problem:code-invalid', code: 'code-invalid', attemptsLeft: 2 },
        { status: 400, statusText: 'Bad Request' },
      );
    await render(harness);
    expect(byTestId('phone-code-error').textContent).toContain('Encore 2 essai(s)');

    (byTestId('phone-confirm') as HTMLButtonElement).click();
    http
      .expectOne(`${VERIFICATION}/confirm`)
      .flush(
        { type: 'urn:soukly:problem:code-invalid', code: 'code-invalid', attemptsLeft: 0 },
        { status: 400, statusText: 'Bad Request' },
      );
    await render(harness);
    expect(byTestId('phone-send-WHATSAPP')).not.toBeNull();
  });

  it('says how long to wait when too many codes were asked for', async () => {
    const { harness, byTestId } = await setup();
    byTestId('phone-send-SMS').click();
    http
      .expectOne(VERIFICATION)
      .flush(
        { type: 'urn:soukly:problem:code-limit-reached', code: 'code-limit-reached' },
        { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '1800' } },
      );
    await render(harness);
    expect(byTestId('phone-error').textContent).toContain('Réessayez dans 30 min');
  });

  it('verifies a new number given in the address, which is sent with the code', async () => {
    const { harness, byTestId } = await setup(
      { ...STATUS, verified: true },
      '/fr/account/phone?number=%2B21698765432',
    );
    expect(byTestId('phone-send-intro').textContent).toContain('98 765 432');
    byTestId('phone-send-WHATSAPP').click();
    const request = http.expectOne(VERIFICATION);
    expect(request.request.body).toEqual({ phone: '+21698765432', channel: 'WHATSAPP' });
    request.flush({ ...STATUS, verified: true, pending: pending({ newNumber: true }) });
    await render(harness);
    expect(byTestId('phone-code')).not.toBeNull();
  });

  it('says when the number is already verified, or when codes cannot be sent', async () => {
    const verified = await setup({ ...STATUS, verified: true });
    expect(verified.byTestId('phone-already-verified').textContent).toContain('20 123 456');
    http.verify();
    TestBed.resetTestingModule();

    const off = await setup({ ...STATUS, available: false, channels: [] });
    expect(off.byTestId('phone-unavailable')).not.toBeNull();
  });

  it('keeps the number and the code left to right on the Arabic page', async () => {
    const { byTestId } = await setup({ ...STATUS, pending: pending() }, '/ar/account/phone');
    expect(byTestId('phone-code').getAttribute('dir')).toBe('ltr');
    expect(byTestId('phone-code-intro').querySelector('bdi')?.textContent).toBe('+216 •• ••• 456');
  });
});
