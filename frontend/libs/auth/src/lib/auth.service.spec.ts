import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';
import { BEFORE_SIGN_OUT } from './push-notifications';
import { sessionResponse } from './testing';
import { SIGNED_OUT_KEY, TOKEN_STORE, TokenStore } from './token-store';

/** The secure storage of the app, in memory. */
class MemoryTokenStore implements TokenStore {
  readonly mode = 'body' as const;
  value: string | null = null;
  read = vi.fn(async () => this.value);
  write = vi.fn(async (token: string) => {
    this.value = token;
  });
  clear = vi.fn(async () => {
    this.value = null;
  });
}

/** Lets the awaited reads of the store run before the next HTTP call is expected. */
const settle = () => new Promise((resolve) => setTimeout(resolve));

describe('AuthService', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    localStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('opens a session on login, with the user and the first-login flag', async () => {
    const login = auth.login('amira@example.tn', 'Jasmin-de-Carthage-2026');
    const request = http.expectOne('/api/users/login');
    expect(request.request.body).toEqual({
      email: 'amira@example.tn',
      password: 'Jasmin-de-Carthage-2026',
    });
    expect(request.request.withCredentials).toBe(true);
    expect(request.request.headers.has('X-Soukly-Client')).toBe(false);
    request.flush(sessionResponse('token-1', true));

    expect(await login).toEqual({ firstLogin: true });
    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.user()?.displayName).toBe('Amira');
    expect(auth.accessToken()).toBe('token-1');
  });

  it('updates the signed-in member after a profile change, and nothing without a session', async () => {
    auth.updateUser({ displayName: 'Nobody' });
    expect(auth.user()).toBeNull();

    const login = auth.login('amira@example.tn', 'Jasmin-de-Carthage-2026');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;
    auth.updateUser({ displayName: 'Amira Ben Salah', preferredLanguage: 'ar' });

    expect(auth.user()?.displayName).toBe('Amira Ben Salah');
    expect(auth.user()?.preferredLanguage).toBe('ar');
    expect(auth.accessToken()).toBe('token-1');
  });

  it('keeps the access token in memory only', async () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem');
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;

    expect(setItem).not.toHaveBeenCalled();
    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('token-1');
    expect(document.cookie).not.toContain('token-1');
    setItem.mockRestore();
  });

  it('rejects with the API error and stays signed out when the login fails', async () => {
    const login = auth.login('amira@example.tn', 'wrong');
    http
      .expectOne('/api/users/login')
      .flush(
        { type: 'urn:soukly:problem:invalid-credentials' },
        { status: 401, statusText: 'Unauthorized' },
      );

    await expect(login).rejects.toMatchObject({ status: 401 });
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('opens a session when a new password is chosen with a reset link', async () => {
    const reset = auth.resetPassword('reset-token', 'Sidi-Bou-Said-bleu-42');
    const request = http.expectOne('/api/users/password/reset');
    expect(request.request.body).toEqual({
      token: 'reset-token',
      newPassword: 'Sidi-Bou-Said-bleu-42',
    });
    expect(request.request.withCredentials).toBe(true);
    request.flush(sessionResponse('token-2'));

    await reset;
    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.accessToken()).toBe('token-2');
  });

  it('stays signed out when the reset link is refused', async () => {
    const reset = auth.resetPassword('used-token', 'Sidi-Bou-Said-bleu-42');
    http
      .expectOne('/api/users/password/reset')
      .flush(
        { type: 'urn:soukly:problem:reset-token-invalid' },
        { status: 400, statusText: 'Bad Request' },
      );

    await expect(reset).rejects.toMatchObject({ status: 400 });
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('shares one refresh between concurrent callers', async () => {
    const first = auth.refresh();
    const second = auth.refresh();
    const requests = http.match('/api/users/refresh');
    expect(requests).toHaveLength(1);
    requests[0].flush(sessionResponse('token-2'));

    expect(await Promise.all([first, second])).toEqual([true, true]);
    expect(auth.accessToken()).toBe('token-2');

    // Once done, the next refresh is a new call.
    const third = auth.refresh();
    http.expectOne('/api/users/refresh').flush(sessionResponse('token-3'));
    expect(await third).toBe(true);
  });

  it('clears the session when the refresh fails', async () => {
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;

    const refresh = auth.refresh();
    http
      .expectOne('/api/users/refresh')
      .flush(
        { type: 'urn:soukly:problem:session-expired' },
        { status: 401, statusText: 'Unauthorized' },
      );

    expect(await refresh).toBe(false);
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('restores the session once, and tells when it is known', async () => {
    const restore = auth.restore();
    expect(auth.restore()).toBe(restore);
    http.expectOne('/api/users/refresh').flush(sessionResponse('token-1'));
    await auth.whenRestored();

    expect(auth.user()?.displayName).toBe('Amira');
  });

  it('skips the start-up refresh in a browser known to be signed out, until the next sign-in', async () => {
    // A visitor whose refresh was refused once (no cookie): the next start does not ask again.
    const first = auth.refresh();
    http
      .expectOne('/api/users/refresh')
      .flush(
        { type: 'urn:soukly:problem:unauthorized' },
        { status: 401, statusText: 'Unauthorized' },
      );
    expect(await first).toBe(false);
    expect(localStorage.getItem(SIGNED_OUT_KEY)).toBe('1');

    await auth.restore();
    http.expectNone('/api/users/refresh');
    expect(auth.isAuthenticated()).toBe(false);

    // Signing in forgets the flag: the next refresh goes to the server again.
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;
    expect(localStorage.getItem(SIGNED_OUT_KEY)).toBeNull();
    const renewed = auth.refresh();
    http.expectOne('/api/users/refresh').flush(sessionResponse('token-2'));
    expect(await renewed).toBe(true);
  });

  it('still tries the refresh when the flag was never stored (signed in before it existed)', async () => {
    const restore = auth.restore();
    http.expectOne('/api/users/refresh').flush(sessionResponse('token-1'));
    await restore;
    expect(auth.isAuthenticated()).toBe(true);
  });

  it('logs out on the server and in the page, even when the call fails', async () => {
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;

    const logout = auth.logout();
    const request = http.expectOne('/api/users/logout');
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush(null, { status: 503, statusText: 'Unavailable' });
    await logout;

    expect(auth.isAuthenticated()).toBe(false);
  });
});

describe('AuthService in the mobile app (native flow, MOB-03)', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let store: MemoryTokenStore;

  beforeEach(() => {
    store = new MemoryTokenStore();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        { provide: TOKEN_STORE, useValue: store },
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function native(accessToken: string, refreshToken: string, firstLogin = false) {
    return { ...sessionResponse(accessToken, firstLogin), refreshToken };
  }

  async function signIn(): Promise<void> {
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(native('token-1', 'refresh-1', true));
    await login;
  }

  it('signs in with the mobile header and stores the refresh token of the body', async () => {
    const login = auth.login('amira@example.tn', 'secret-password');
    const request = http.expectOne('/api/users/login');
    expect(request.request.headers.get('X-Soukly-Client')).toBe('mobile');
    request.flush(native('token-1', 'refresh-1', true));

    expect(await login).toEqual({ firstLogin: true });
    expect(store.value).toBe('refresh-1');
    expect(auth.accessToken()).toBe('token-1');
  });

  it('keeps the tokens out of localStorage, sessionStorage and cookies', async () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem');
    await signIn();

    expect(setItem).not.toHaveBeenCalled();
    const stored = JSON.stringify({ ...localStorage, ...sessionStorage }) + document.cookie;
    expect(stored).not.toContain('refresh-1');
    expect(stored).not.toContain('token-1');
    setItem.mockRestore();
  });

  it('restores the session when the app opens again, with the stored token and no cookie', async () => {
    store.value = 'refresh-1';

    const restore = auth.restore();
    await settle();
    const request = http.expectOne('/api/users/refresh');
    expect(request.request.body).toEqual({ refreshToken: 'refresh-1' });
    expect(request.request.headers.get('X-Soukly-Client')).toBe('mobile');
    request.flush(native('token-2', 'refresh-2'));
    await restore;

    expect(auth.isAuthenticated()).toBe(true);
    expect(auth.accessToken()).toBe('token-2');
    expect(store.value).toBe('refresh-2');
  });

  it('calls nothing at start-up when no token is stored', async () => {
    expect(await auth.refresh()).toBe(false);
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('shares one refresh between concurrent callers', async () => {
    store.value = 'refresh-1';
    const first = auth.refresh();
    const second = auth.refresh();
    await settle();
    const requests = http.match('/api/users/refresh');
    expect(requests).toHaveLength(1);
    requests[0].flush(native('token-2', 'refresh-2'));

    expect(await Promise.all([first, second])).toEqual([true, true]);
  });

  it('wipes the stored token when user-service ended the session', async () => {
    store.value = 'refresh-1';
    const refresh = auth.refresh();
    await settle();
    http
      .expectOne('/api/users/refresh')
      .flush(
        { type: 'urn:soukly:problem:session-revoked' },
        { status: 401, statusText: 'Unauthorized' },
      );

    expect(await refresh).toBe(false);
    expect(store.value).toBeNull();
  });

  it('keeps the stored token after a network error, for the next start', async () => {
    store.value = 'refresh-1';
    const refresh = auth.refresh();
    await settle();
    http.expectOne('/api/users/refresh').error(new ProgressEvent('error'));

    expect(await refresh).toBe(false);
    expect(auth.isAuthenticated()).toBe(false);
    expect(store.value).toBe('refresh-1');
  });

  it('revokes the stored token on logout and wipes it even when the call fails', async () => {
    await signIn();

    const logout = auth.logout();
    await settle();
    const request = http.expectOne('/api/users/logout');
    expect(request.request.body).toEqual({ refreshToken: 'refresh-1' });
    expect(request.request.headers.get('X-Soukly-Client')).toBe('mobile');
    request.flush(null, { status: 503, statusText: 'Unavailable' });
    await logout;

    expect(auth.isAuthenticated()).toBe(false);
    expect(store.value).toBeNull();
  });

  it('wipes the stored token when the session is cleared (account deleted)', async () => {
    await signIn();

    await auth.clear();

    expect(auth.isAuthenticated()).toBe(false);
    expect(store.value).toBeNull();
  });

  it('stores the new token of a password reset', async () => {
    const reset = auth.resetPassword('reset-token', 'Sidi-Bou-Said-bleu-42');
    const request = http.expectOne('/api/users/password/reset');
    expect(request.request.headers.get('X-Soukly-Client')).toBe('mobile');
    request.flush(native('token-3', 'refresh-3'));
    await reset;

    expect(store.value).toBe('refresh-3');
  });

  it('gives the header and the stored token to tell this device apart', async () => {
    await signIn();

    expect(await auth.deviceSession()).toEqual({
      headers: { 'X-Soukly-Client': 'mobile' },
      refreshToken: 'refresh-1',
    });
  });
});

describe('AuthService sign-out hooks (MOB-06)', () => {
  it('runs every hook while the session is open, then signs out even when one fails', async () => {
    const calls: string[] = [];
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
        {
          provide: BEFORE_SIGN_OUT,
          multi: true,
          useValue: async () => {
            calls.push(
              `forget device, signed in: ${TestBed.inject(AuthService).isAuthenticated()}`,
            );
          },
        },
        {
          provide: BEFORE_SIGN_OUT,
          multi: true,
          useValue: () => Promise.reject(new Error('offline')),
        },
      ],
    });
    const auth = TestBed.inject(AuthService);
    const http = TestBed.inject(HttpTestingController);
    const login = auth.login('amira@example.tn', 'secret-password');
    http.expectOne('/api/users/login').flush(sessionResponse('token-1'));
    await login;

    const logout = auth.logout();
    await settle();
    http.expectOne('/api/users/logout').flush(null);
    await logout;

    expect(calls).toEqual(['forget device, signed in: true']);
    expect(auth.isAuthenticated()).toBe(false);
    http.verify();
  });
});
