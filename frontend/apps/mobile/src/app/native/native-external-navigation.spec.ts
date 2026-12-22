import { TestBed } from '@angular/core/testing';
import { NativeBridge } from './native-bridge';
import { NativeExternalNavigation } from './native-external-navigation';

describe('NativeExternalNavigation', () => {
  it('opens the Meta login in the in-app browser on a device', () => {
    const bridge = { isNative: () => true, openInBrowser: vi.fn() };
    TestBed.configureTestingModule({
      providers: [NativeExternalNavigation, { provide: NativeBridge, useValue: bridge }],
    });

    TestBed.inject(NativeExternalNavigation).go('https://www.facebook.com/v26.0/dialog/oauth');

    expect(bridge.openInBrowser).toHaveBeenCalledWith(
      'https://www.facebook.com/v26.0/dialog/oauth',
    );
  });

  it('opens a WhatsApp chat in the app when it is installed', async () => {
    const bridge = {
      isNative: () => true,
      openInApp: vi.fn().mockResolvedValue(true),
      openInBrowser: vi.fn(),
    };
    TestBed.configureTestingModule({
      providers: [NativeExternalNavigation, { provide: NativeBridge, useValue: bridge }],
    });

    const handled = TestBed.inject(NativeExternalNavigation).openApp('https://wa.me/21620123456', [
      'com.whatsapp',
    ]);
    await Promise.resolve();

    expect(handled).toBe(true);
    expect(bridge.openInApp).toHaveBeenCalledWith('https://wa.me/21620123456', ['com.whatsapp']);
    expect(bridge.openInBrowser).not.toHaveBeenCalled();
  });

  it('falls back to the in-app browser when the app is not installed', async () => {
    const bridge = {
      isNative: () => true,
      openInApp: vi.fn().mockResolvedValue(false),
      openInBrowser: vi.fn(),
    };
    TestBed.configureTestingModule({
      providers: [NativeExternalNavigation, { provide: NativeBridge, useValue: bridge }],
    });

    TestBed.inject(NativeExternalNavigation).openApp('https://www.instagram.com/p/DAbCdEf123/', [
      'com.instagram.android',
    ]);
    await vi.waitFor(() =>
      expect(bridge.openInBrowser).toHaveBeenCalledWith('https://www.instagram.com/p/DAbCdEf123/'),
    );
  });

  it('lets the link be followed in a browser', () => {
    const bridge = { isNative: () => false, openInApp: vi.fn() };
    TestBed.configureTestingModule({
      providers: [NativeExternalNavigation, { provide: NativeBridge, useValue: bridge }],
    });

    expect(TestBed.inject(NativeExternalNavigation).openApp('https://wa.me/1', [])).toBe(false);
    expect(bridge.openInApp).not.toHaveBeenCalled();
  });
});
