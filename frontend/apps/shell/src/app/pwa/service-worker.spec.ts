import { registerServiceWorker, SERVICE_WORKER_URL } from './service-worker';

describe('registerServiceWorker', () => {
  function fakeWindow(readyState: DocumentReadyState, withServiceWorker = true) {
    const register = vi.fn(() => Promise.resolve({}));
    const listeners: Record<string, () => void> = {};
    const window = {
      navigator: withServiceWorker ? { serviceWorker: { register } } : {},
      document: { readyState },
      addEventListener: vi.fn((type: string, listener: () => void) => (listeners[type] = listener)),
    } as unknown as Window & typeof globalThis;
    return { window, register, listeners };
  }

  it('registers the service worker for the whole site once the page has loaded', () => {
    const { window, register, listeners } = fakeWindow('loading');

    registerServiceWorker(window);
    expect(register).not.toHaveBeenCalled();

    listeners['load']();
    expect(register).toHaveBeenCalledWith(SERVICE_WORKER_URL, { scope: '/' });
  });

  it('registers at once when the page has already loaded', () => {
    const { window, register } = fakeWindow('complete');

    registerServiceWorker(window);

    expect(register).toHaveBeenCalledOnce();
  });

  it('does nothing in a browser without service workers', () => {
    const { window } = fakeWindow('complete', false);

    expect(() => registerServiceWorker(window)).not.toThrow();
    expect(window.addEventListener).not.toHaveBeenCalled();
  });
});
