import { TestBed } from '@angular/core/testing';
import { NativeBridge } from './native-bridge';
import { NativeShareSheet } from './native-share-sheet';

const CONTENT = {
  title: 'Golf 7',
  text: 'Golf 7 · 45 000 DT',
  url: 'https://soukly.tn/fr/listings/1',
};

function sheet(bridge: Partial<NativeBridge>): NativeShareSheet {
  TestBed.configureTestingModule({
    providers: [NativeShareSheet, { provide: NativeBridge, useValue: bridge }],
  });
  return TestBed.inject(NativeShareSheet);
}

describe('NativeShareSheet', () => {
  it('opens the native share sheet with the title, the price and the public address', async () => {
    const share = vi.fn().mockResolvedValue(undefined);
    expect(await sheet({ isNative: () => true, share }).share(CONTENT)).toBe('shown');
    expect(share).toHaveBeenCalledWith(CONTENT);
  });

  it('keeps the web behaviour in a browser', async () => {
    const share = vi.fn();
    const outcome = await sheet({ isNative: () => false, share }).share(CONTENT);
    expect(share).not.toHaveBeenCalled();
    expect(['shown', 'copied', 'failed']).toContain(outcome);
  });
});
