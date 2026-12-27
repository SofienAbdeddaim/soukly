import { TestBed } from '@angular/core/testing';
import { TRAFFIC_PLATFORM } from '../traffic-pings';
import { CONSENT_COOKIE, CONSENT_POLICY_VERSION, ConsentStore } from './consent';

function clearCookies(): void {
  for (const part of document.cookie.split(';')) {
    const name = part.split('=')[0].trim();
    if (name) {
      document.cookie = `${name}=; Path=/; Max-Age=0`;
    }
  }
}

function cookie(name: string): string | undefined {
  return document.cookie
    .split(';')
    .map((part) => part.trim())
    .find((part) => part.startsWith(`${name}=`))
    ?.slice(name.length + 1);
}

describe('ConsentStore', () => {
  function store(platform: 'web' | 'app' = 'web'): ConsentStore {
    TestBed.configureTestingModule({
      providers: [{ provide: TRAFFIC_PLATFORM, useValue: platform }],
    });
    return TestBed.inject(ConsentStore);
  }

  afterEach(() => clearCookies());

  it('asks on a first visit and allows nothing', () => {
    const consent = store();

    expect(consent.pending()).toBe(true);
    expect(consent.marketing()).toBe(false);
  });

  it('keeps an acceptance in its first-party cookie with the policy version', () => {
    const consent = store();
    consent.accept();

    expect(consent.pending()).toBe(false);
    expect(consent.marketing()).toBe(true);
    const value = JSON.parse(decodeURIComponent(cookie(CONSENT_COOKIE) ?? ''));
    expect(value).toMatchObject({ v: CONSENT_POLICY_VERSION, marketing: true });
  });

  it('reads the choice of an earlier visit', () => {
    document.cookie = `${CONSENT_COOKIE}=${encodeURIComponent(
      JSON.stringify({ v: CONSENT_POLICY_VERSION, marketing: false, at: '2026-12-01T10:00:00Z' }),
    )}; Path=/`;

    const consent = store();

    expect(consent.pending()).toBe(false);
    expect(consent.marketing()).toBe(false);
  });

  it('asks again after a change of the policy version or with a damaged cookie', () => {
    document.cookie = `${CONSENT_COOKIE}=${encodeURIComponent(
      JSON.stringify({
        v: CONSENT_POLICY_VERSION - 1,
        marketing: true,
        at: '2026-01-01T10:00:00Z',
      }),
    )}; Path=/`;
    expect(store().pending()).toBe(true);

    TestBed.resetTestingModule();
    document.cookie = `${CONSENT_COOKIE}=%7Bnot-json; Path=/`;
    expect(store().pending()).toBe(true);
  });

  it('deletes the cookies of the Pixel when consent is withdrawn', () => {
    const consent = store();
    consent.accept();
    document.cookie = '_fbp=fb.1.123.456; Path=/';

    consent.refuse();

    expect(cookie('_fbp')).toBeUndefined();
    expect(consent.marketing()).toBe(false);
  });

  it('closes the preferences sheet once a choice is saved', () => {
    const consent = store();
    consent.openSettings();
    consent.save(true);

    expect(consent.settingsOpen()).toBe(false);
  });

  it('never asks nor allows anything in the mobile app', () => {
    document.cookie = `${CONSENT_COOKIE}=${encodeURIComponent(
      JSON.stringify({ v: CONSENT_POLICY_VERSION, marketing: true, at: '2026-12-01T10:00:00Z' }),
    )}; Path=/`;

    const consent = store('app');

    expect(consent.pending()).toBe(false);
    expect(consent.marketing()).toBe(false);
  });
});
