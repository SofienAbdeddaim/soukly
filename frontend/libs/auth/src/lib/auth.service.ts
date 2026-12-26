import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { computed, inject, Injectable, Injector, signal } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { BEFORE_SIGN_OUT } from './push-notifications';
import { AuthUser, SESSION_URLS, SessionResponse } from './session';
import { CLIENT_HEADER, MOBILE_CLIENT, TOKEN_STORE } from './token-store';

/** The app has no stored refresh token, or the browser is known to be signed out: nothing to refresh. */
class NoStoredSession extends Error {}

interface OpenSession {
  accessToken: string;
  user: AuthUser;
}

/**
 * Session of the visitor on the front end, shared by the shell and every remote (singleton of the
 * federation). The access token lives in memory only: never in localStorage, sessionStorage or a
 * readable cookie. The session itself is the refresh token: on the web site, the HttpOnly cookie
 * set by user-service; in the mobile app (MOB-03), the token kept by the `TOKEN_STORE` in the
 * device secure storage. A page reload, or the app opened again, restores it with `refresh`.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly store = inject(TOKEN_STORE);
  // Read at sign-out only: a hook may need services that inject this one.
  private readonly injector = inject(Injector);
  private readonly session = signal<OpenSession | null>(null);
  private refreshing: Promise<boolean> | null = null;
  private restoring: Promise<void> | null = null;

  /** The signed-in member, or null. */
  readonly user = computed(() => this.session()?.user ?? null);
  /** The member is an owner of Soukly: the owner dashboard and its link show. */
  readonly isOwner = computed(() => this.session()?.user.owner === true);
  readonly isAuthenticated = computed(() => this.session() !== null);

  accessToken(): string | null {
    return this.session()?.accessToken ?? null;
  }

  /**
   * Opens a session. Rejects with the `HttpErrorResponse` of the API (`invalid-credentials`,
   * `email-not-verified`, `429`…), which the login page translates.
   */
  async login(email: string, password: string): Promise<{ firstLogin: boolean }> {
    const response = await firstValueFrom(
      this.http.post<SessionResponse>(
        SESSION_URLS.login,
        { email, password },
        { headers: this.clientHeaders() },
      ),
    );
    await this.open(response);
    return { firstLogin: response.firstLogin === true };
  }

  /**
   * Chooses a new password with the token of a reset link (AUTH-04). user-service signs out every
   * other device and opens a session for this one, exactly like `login`. Rejects with the
   * `HttpErrorResponse` of the API (`reset-token-invalid`, `validation-failed`, `429`…).
   */
  async resetPassword(token: string, newPassword: string): Promise<void> {
    const response = await firstValueFrom(
      this.http.post<SessionResponse>(
        SESSION_URLS.resetPassword,
        { token, newPassword },
        { headers: this.clientHeaders() },
      ),
    );
    await this.open(response);
  }

  /**
   * Renews the access token with the refresh token (the cookie on the web, the stored token in the
   * app); resolves to false, with the session cleared, when it is missing, expired or revoked. Calls
   * made while a refresh is running share it: two refreshes in parallel with the same token would
   * look like a stolen token to user-service, which then revokes the session.
   *
   * In the app, the stored token is wiped only when user-service ended the session (401): after a
   * network error it stays, so the next start (or the next call) can still restore the session.
   */
  refresh(): Promise<boolean> {
    this.refreshing ??= this.renewAndOpen().finally(() => (this.refreshing = null));
    return this.refreshing;
  }

  private async renewAndOpen(): Promise<boolean> {
    try {
      await this.open(await this.renew());
      return true;
    } catch (error: unknown) {
      this.session.set(null);
      if (sessionEnded(error)) {
        await this.store.clear();
      }
      return false;
    }
  }

  /** Restores the session of a previous visit, once, when the app starts. */
  restore(): Promise<void> {
    this.restoring ??= this.refresh().then(() => undefined);
    return this.restoring;
  }

  /** Resolves when the session restored at start-up is known (immediately if none was started). */
  whenRestored(): Promise<void> {
    return this.restoring ?? Promise.resolve();
  }

  /**
   * Closes the session on the server (revokes the refresh token) and here, even if the call fails:
   * the app wipes its stored token in every case. The `BEFORE_SIGN_OUT` hooks of the app run
   * first, while the session is still open.
   */
  async logout(): Promise<void> {
    const hooks = this.injector.get(BEFORE_SIGN_OUT, [], { optional: true }) ?? [];
    if (hooks.length > 0) {
      await Promise.allSettled(hooks.map((hook) => hook()));
    }
    try {
      const body = this.native() ? { refreshToken: await this.store.read() } : null;
      await firstValueFrom(
        this.http.post<void>(SESSION_URLS.logout, body, { headers: this.clientHeaders() }),
      );
    } catch {
      // The access token is forgotten anyway; the cookie expires on its own.
    } finally {
      await this.clear();
    }
  }

  /**
   * What tells this device apart to the endpoints that keep it signed in, such as the change of
   * password (AUTH-05): on the web the cookie travels by itself, so nothing; in the app, the header
   * of the native flow and the stored refresh token, to put in the body.
   */
  async deviceSession(): Promise<{ headers: Record<string, string>; refreshToken?: string }> {
    if (!this.native()) {
      return { headers: {} };
    }
    const refreshToken = await this.store.read();
    return { headers: this.clientHeaders(), ...(refreshToken ? { refreshToken } : {}) };
  }

  /**
   * Updates the signed-in member after a change of their profile (AUTH-05), so that the header shows
   * the new name at once. Does nothing without a session.
   */
  updateUser(changes: Partial<Omit<AuthUser, 'id'>>): void {
    this.session.update((session) =>
      session ? { ...session, user: { ...session.user, ...changes } } : session,
    );
  }

  /**
   * Forgets the session here without calling the server, for a session that the server already
   * ended (account deleted): the app also wipes its stored refresh token.
   */
  clear(): Promise<void> {
    this.session.set(null);
    return this.store.clear();
  }

  private native(): boolean {
    return this.store.mode === 'body';
  }

  private clientHeaders(): Record<string, string> {
    return this.native() ? { [CLIENT_HEADER]: MOBILE_CLIENT } : {};
  }

  private async renew(): Promise<SessionResponse> {
    if (!this.native()) {
      if (this.store.knownSignedOut?.()) {
        throw new NoStoredSession();
      }
      return firstValueFrom(this.http.post<SessionResponse>(SESSION_URLS.refresh, null));
    }
    const refreshToken = await this.store.read();
    if (!refreshToken) {
      throw new NoStoredSession();
    }
    return firstValueFrom(
      this.http.post<SessionResponse>(
        SESSION_URLS.refresh,
        { refreshToken },
        { headers: this.clientHeaders() },
      ),
    );
  }

  /**
   * In the app, the new refresh token is stored before the session counts as open; on the web, the
   * store only forgets that the browser was signed out (the token is the cookie).
   */
  private async open(response: SessionResponse): Promise<void> {
    if (this.native()) {
      if (!response.refreshToken) {
        throw new Error('No refresh token in the session response of the native flow');
      }
      await this.store.write(response.refreshToken);
    } else {
      await this.store.write('');
    }
    this.session.set({ accessToken: response.accessToken, user: response.user });
  }
}

/** user-service ended the session (expired, revoked, reused), or the app has none stored. */
function sessionEnded(error: unknown): boolean {
  return (
    error instanceof NoStoredSession || (error instanceof HttpErrorResponse && error.status === 401)
  );
}
