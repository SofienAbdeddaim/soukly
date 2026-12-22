import { DOCUMENT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ShareContent, ShareSheet, shareText } from './share-sheet';

const CONTENT: ShareContent = {
  title: 'Golf 7',
  text: 'Golf 7 · 45 000 DT',
  url: 'https://soukly.tn/fr/listings/1',
};

function sheet(navigator: Partial<Navigator>): ShareSheet {
  TestBed.configureTestingModule({
    providers: [{ provide: DOCUMENT, useValue: { defaultView: { navigator } } }],
  });
  return TestBed.inject(ShareSheet);
}

describe('ShareSheet', () => {
  it('opens the Web Share API with the title, the price and the address', async () => {
    const share = vi.fn().mockResolvedValue(undefined);
    expect(await sheet({ share }).share(CONTENT)).toBe('shown');
    expect(share).toHaveBeenCalledWith(CONTENT);
  });

  it('says nothing when the sheet is closed without sharing', async () => {
    const share = vi.fn().mockRejectedValue(new DOMException('Cancelled', 'AbortError'));
    expect(await sheet({ share }).share(CONTENT)).toBe('shown');
  });

  it('copies the address without Web Share API', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    const clipboard = { writeText } as unknown as Clipboard;
    expect(await sheet({ clipboard }).share(CONTENT)).toBe('copied');
    expect(writeText).toHaveBeenCalledWith('https://soukly.tn/fr/listings/1');
  });

  it('fails without Web Share API nor clipboard', async () => {
    expect(await sheet({}).share(CONTENT)).toBe('failed');
  });

  it('fails when the clipboard refuses', async () => {
    const clipboard = { writeText: vi.fn().mockRejectedValue(new Error()) } as unknown as Clipboard;
    expect(await sheet({ clipboard }).share(CONTENT)).toBe('failed');
  });
});

describe('shareText', () => {
  it('puts the price after the title', () => {
    expect(shareText('Golf 7', '45 000 DT')).toBe('Golf 7 · 45 000 DT');
  });

  it('keeps the title alone on quote', () => {
    expect(shareText('Plombier', null)).toBe('Plombier');
  });
});
