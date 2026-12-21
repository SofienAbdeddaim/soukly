import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService, authInterceptor, sessionResponse } from '@soukly/auth';
import { NativeBridge } from './native-bridge';
import { DEVICE_KEY, NativePush } from './native-push';

@Component({ template: '' })
class Blank {}

const LISTING = '0b7c2d4e-6f8a-4b1c-9d3e-5f7a9b1c3d5e';

class FakeBridge {
  permission: 'granted' | 'denied' | 'prompt' = 'prompt';
  answer: 'granted' | 'denied' = 'granted';
  registered: ((id: string) => void) | null = null;
  tapped: ((data: unknown) => void) | null = null;
  isNative = () => true;
  platform = () => 'android' as const;
  appVersion = vi.fn(async () => '1.4.0');
  pushPermission = vi.fn(async () => this.permission);
  requestPushPermission = vi.fn(async () => (this.permission = this.answer));
  registerPush = vi.fn(async () => this.registered?.('fid-123'));
  unregisterPush = vi.fn(async () => undefined);
  onPushRegistered = (listener: (id: string) => void) => (this.registered = listener);
  onPushTapped = (listener: (data: unknown) => void) => (this.tapped = listener);
}

const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('NativePush', () => {
  let bridge: FakeBridge;
  let http: HttpTestingController;
  let push: NativePush;
  let auth: AuthService;

  beforeEach(() => {
    localStorage.clear();
    bridge = new FakeBridge();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: '**', component: Blank }]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: NativeBridge, useValue: bridge },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    push = TestBed.inject(NativePush);
    push.start();
  });

  afterEach(() => http.verify());

  async function signIn(): Promise<void> {
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;
    TestBed.tick();
    await settle();
  }

  it('never asks the permission by itself, even for a signed-in member', async () => {
    await signIn();

    expect(bridge.requestPushPermission).not.toHaveBeenCalled();
    expect(bridge.registerPush).not.toHaveBeenCalled();
  });

  it('asks the permission when enabled, then records the device of the account', async () => {
    await signIn();

    const enabled = push.enable();
    await settle();
    const request = http.expectOne('/api/users/me/devices');
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.get('Authorization')).toBe('Bearer token-1');
    expect(request.request.body).toEqual({
      token: 'fid-123',
      platform: 'android',
      appVersion: '1.4.0',
    });
    request.flush({ id: 'device-1' });

    expect(await enabled).toBe('granted');
    await settle();
    expect(localStorage.getItem(DEVICE_KEY)).toBe('device-1');
  });

  it('registers nothing when the member refuses', async () => {
    bridge.answer = 'denied';
    await signIn();

    expect(await push.enable()).toBe('denied');
    expect(bridge.registerPush).not.toHaveBeenCalled();
  });

  it('registers again at each new session once allowed', async () => {
    bridge.permission = 'granted';

    await signIn();

    expect(bridge.registerPush).toHaveBeenCalledTimes(1);
    http.expectOne('/api/users/me/devices').flush({ id: 'device-1' });
  });

  it('forgets the device on the server and unregisters before sign-out', async () => {
    localStorage.setItem(DEVICE_KEY, 'device-1');

    const forgotten = push.forget();
    await settle();
    const request = http.expectOne('/api/users/me/devices/device-1');
    expect(request.request.method).toBe('DELETE');
    request.flush(null, { status: 503, statusText: 'Unavailable' });
    await forgotten;

    expect(bridge.unregisterPush).toHaveBeenCalled();
    expect(localStorage.getItem(DEVICE_KEY)).toBeNull();
  });

  it('opens the page of a tapped notification, and only the pages of notifications', async () => {
    const router = TestBed.inject(Router);

    bridge.tapped?.({ type: 'post-published', path: `/ar/listings/${LISTING}` });
    await settle();
    expect(router.url).toBe(`/ar/listings/${LISTING}`);

    bridge.tapped?.({ type: 'post-failed', path: '/fr/account/social' });
    await settle();
    expect(router.url).toBe('/fr/account/social');

    for (const path of ['https://evil.example/fr', '/fr/account/profile/delete', '//evil', 42]) {
      bridge.tapped?.({ path });
      await settle();
      expect(router.url).toBe('/fr/account/social');
    }
  });
});
