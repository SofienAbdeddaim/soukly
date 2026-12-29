import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PhoneVerificationApi } from './phone-verification-api';

describe('PhoneVerificationApi', () => {
  function setup() {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    return {
      api: TestBed.inject(PhoneVerificationApi),
      http: TestBed.inject(HttpTestingController),
    };
  }

  it('reads the status, sends a code and confirms it', async () => {
    const { api, http } = setup();
    const status = {
      available: true,
      channels: ['WHATSAPP'],
      phone: '+21620123456',
      verified: false,
    };

    const read = api.status();
    http.expectOne('/api/users/me/phone/verification').flush(status);
    expect(await read).toEqual(status);

    const send = api.send({ channel: 'SMS' });
    const sent = http.expectOne('/api/users/me/phone/verification');
    expect(sent.request.method).toBe('POST');
    expect(sent.request.body).toEqual({ channel: 'SMS' });
    sent.flush(status, { status: 202, statusText: 'Accepted' });
    await send;

    const confirm = api.confirm('123456');
    const confirmed = http.expectOne('/api/users/me/phone/verification/confirm');
    expect(confirmed.request.body).toEqual({ code: '123456' });
    confirmed.flush({ ...status, verified: true });
    expect((await confirm).verified).toBe(true);

    const current = api.startWhatsApp();
    const started = http.expectOne('/api/users/me/phone/verification/whatsapp');
    expect(started.request.method).toBe('POST');
    expect(started.request.body).toEqual({});
    started.flush(status);
    await current;

    const change = api.startWhatsApp('+21698765432');
    const changed = http.expectOne('/api/users/me/phone/verification/whatsapp');
    expect(changed.request.body).toEqual({ phone: '+21698765432' });
    changed.flush(status);
    await change;
    http.verify();
  });
});
