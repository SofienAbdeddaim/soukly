import { SecureStorage } from '@capgo/capacitor-secure-storage';
import { TokenStore } from '@soukly/auth';

/** Key of the refresh token in the secure storage. */
export const REFRESH_TOKEN_KEY = 'refresh_token';

/** The calls of the secure-storage plugin used here, so that tests replace it. */
export type SecureStorageLike = Pick<typeof SecureStorage, 'get' | 'set' | 'remove'>;

/**
 * Refresh token of the app (MOB-03) in the device secure storage, through
 * `@capgo/capacitor-secure-storage`:
 * - iOS: Keychain item readable after the first unlock, kept on this device only (no iCloud sync,
 *   not restored on another device);
 * - Android: encrypted with an AES-256-GCM key of the Android Keystore (left out of the backups,
 *   see `data_extraction_rules.xml`).
 * Only used on a device: the web fallback of the plugin is localStorage, which must never hold it.
 * The token is never logged, not even in an error.
 */
export class SecureTokenStore implements TokenStore {
  readonly mode = 'body' as const;

  constructor(private readonly storage: SecureStorageLike = SecureStorage) {}

  async read(): Promise<string | null> {
    try {
      const { value } = await this.storage.get({ key: REFRESH_TOKEN_KEY });
      return value || null;
    } catch {
      // Unreadable (for instance a Keystore key lost after a restore): as if signed out.
      await this.clear();
      return null;
    }
  }

  write(refreshToken: string): Promise<void> {
    return this.storage.set({
      key: REFRESH_TOKEN_KEY,
      value: refreshToken,
      sync: false,
      accessibility: 'afterFirstUnlockThisDeviceOnly',
    });
  }

  async clear(): Promise<void> {
    try {
      await this.storage.remove({ key: REFRESH_TOKEN_KEY });
    } catch {
      // Nothing to wipe, or the storage is unavailable: nothing more can be done.
    }
  }
}
