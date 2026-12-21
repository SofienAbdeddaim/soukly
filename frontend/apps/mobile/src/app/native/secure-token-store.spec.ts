import { REFRESH_TOKEN_KEY, SecureStorageLike, SecureTokenStore } from './secure-token-store';

function fakeStorage(): SecureStorageLike & { values: Map<string, string> } {
  const values = new Map<string, string>();
  return {
    values,
    get: vi.fn(async ({ key }) => ({ value: values.get(key) ?? null })),
    set: vi.fn(async ({ key, value }) => {
      values.set(key, value);
    }),
    remove: vi.fn(async ({ key }) => {
      values.delete(key);
    }),
  };
}

describe('SecureTokenStore', () => {
  it('is the native flow: the refresh token travels in the bodies', () => {
    expect(new SecureTokenStore(fakeStorage()).mode).toBe('body');
  });

  it('keeps the token on this device only, readable after the first unlock', async () => {
    const storage = fakeStorage();
    const store = new SecureTokenStore(storage);

    await store.write('refresh-1');

    expect(storage.set).toHaveBeenCalledWith({
      key: REFRESH_TOKEN_KEY,
      value: 'refresh-1',
      sync: false,
      accessibility: 'afterFirstUnlockThisDeviceOnly',
    });
    expect(await store.read()).toBe('refresh-1');
  });

  it('reads null when nothing is stored, and after a wipe', async () => {
    const store = new SecureTokenStore(fakeStorage());
    expect(await store.read()).toBeNull();

    await store.write('refresh-1');
    await store.clear();

    expect(await store.read()).toBeNull();
  });

  it('wipes an unreadable token and reads it as signed out', async () => {
    const storage = fakeStorage();
    storage.values.set(REFRESH_TOKEN_KEY, 'refresh-1');
    vi.mocked(storage.get).mockRejectedValueOnce(new Error('Keystore key invalidated'));

    expect(await new SecureTokenStore(storage).read()).toBeNull();
    expect(storage.values.has(REFRESH_TOKEN_KEY)).toBe(false);
  });

  it('never writes to localStorage', async () => {
    const setItem = vi.spyOn(Storage.prototype, 'setItem');
    await new SecureTokenStore(fakeStorage()).write('refresh-1');

    expect(setItem).not.toHaveBeenCalled();
    setItem.mockRestore();
  });
});
