import { HttpClient } from '@angular/common/http';
import { effect, inject, Injectable, Injector } from '@angular/core';
import { Router } from '@angular/router';
import { API_PREFIX, AuthService, PushNotifications, PushPermission } from '@soukly/auth';
import { firstValueFrom } from 'rxjs';
import { NativeBridge } from './native-bridge';

const DEVICES = `${API_PREFIX}/users/me/devices`;

/** Id of this device on the server, to forget it at sign-out; an opaque id, not a secret. */
export const DEVICE_KEY = 'soukly.push-device';

/**
 * Pages a notification may open (MOB-06): "My listings", "My networks" and a listing. Anything
 * else in the data of a message is ignored.
 */
const PUSH_PATH = /^\/(fr|ar|en)\/(account\/(listings|social)|listings\/[0-9a-f-]{36})$/;

/**
 * Push notifications on a device whose build has the Firebase settings (MOB-06), through
 * @capacitor-firebase/messaging and Firebase Installation IDs (FID):
 *
 * - the permission is asked by `enable`, after the explanation of the done page of the first
 *   published listing or from the Notifications settings, never at launch;
 * - for a signed-in member who allowed notifications, the app registers at every start and
 *   sign-in, and sends its FID to user-service (`POST /api/users/me/devices`);
 * - before sign-out, it forgets the device on the server and unregisters the FID;
 * - a tapped notification opens its page, also when it launched the app.
 */
@Injectable({ providedIn: 'root' })
export class NativePush implements PushNotifications {
  private readonly native = inject(NativeBridge);
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly injector = inject(Injector);

  get platform(): 'android' | 'ios' {
    return this.native.platform();
  }

  start(): void {
    this.native.onPushRegistered((installationId) => void this.record(installationId));
    this.native.onPushTapped((data) => void this.open(data));
    // Each new session (restored at start, or a sign-in) registers this device again.
    effect(
      () => {
        if (this.auth.user()?.id) {
          void this.registerIfAllowed();
        }
      },
      { injector: this.injector },
    );
  }

  permission(): Promise<PushPermission> {
    return this.native.pushPermission();
  }

  async enable(): Promise<PushPermission> {
    let permission = await this.permission();
    if (permission === 'prompt') {
      permission = await this.native.requestPushPermission();
    }
    if (permission === 'granted') {
      await this.native.registerPush();
    }
    return permission;
  }

  /** `BEFORE_SIGN_OUT`: while the session is still open. Never fails. */
  async forget(): Promise<void> {
    const id = localStorage.getItem(DEVICE_KEY);
    localStorage.removeItem(DEVICE_KEY);
    if (id) {
      try {
        await firstValueFrom(this.http.delete<void>(`${DEVICES}/${encodeURIComponent(id)}`));
      } catch {
        // The FID is unregistered below: Firebase then refuses it and user-service forgets it.
      }
    }
    try {
      await this.native.unregisterPush();
    } catch {
      // Nothing more to do on this device.
    }
  }

  private async registerIfAllowed(): Promise<void> {
    try {
      if ((await this.permission()) === 'granted') {
        await this.native.registerPush();
      }
    } catch {
      // Tried again at the next start.
    }
  }

  private async record(installationId: string): Promise<void> {
    if (!this.auth.isAuthenticated()) {
      return;
    }
    try {
      const body = {
        token: installationId,
        platform: this.platform,
        appVersion: await this.native.appVersion(),
      };
      const { id } = await firstValueFrom(this.http.post<{ id: string }>(DEVICES, body));
      localStorage.setItem(DEVICE_KEY, id);
    } catch {
      // Tried again at the next start.
    }
  }

  private async open(data: unknown): Promise<void> {
    const path = (data as { path?: unknown } | null | undefined)?.path;
    if (typeof path !== 'string' || !PUSH_PATH.test(path)) {
      return;
    }
    await this.auth.whenRestored();
    await this.router.navigateByUrl(path);
  }
}
