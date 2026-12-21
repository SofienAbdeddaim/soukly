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
});
