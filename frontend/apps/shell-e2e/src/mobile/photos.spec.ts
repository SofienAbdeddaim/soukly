import { expect, Page, test } from '@playwright/test';
import { fakeAccountApi } from '../support/fake-api';
import { draft, fakeListingApi, LISTING_ID } from '../support/fake-listing-api';
import { fakeNativeApp, servePhoto } from '../support/fake-native';

/**
 * Photo step of the app (MOB-04), with a faked Android bridge: the camera and the gallery of
 * the phone instead of the file input, the photos sent without their EXIF data, and a refused
 * permission explained while the other source still works.
 */

/** A JPEG drawn in the browser, with an EXIF segment holding a GPS position added after SOI. */
async function jpegWithGps(page: Page, width: number, height: number): Promise<Buffer> {
  const dataUrl = await page.evaluate(
    ([w, h]) => {
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      const context = canvas.getContext('2d') as CanvasRenderingContext2D;
      context.fillStyle = '#f2b33d';
      context.fillRect(0, 0, w, h);
      return canvas.toDataURL('image/jpeg', 0.92);
    },
    [width, height],
  );
  const jpeg = Buffer.from(dataUrl.split(',')[1], 'base64');
  // APP1 "Exif" with a little-endian TIFF header and a GPS tag (0x8825) in IFD0.
  const tiff = Buffer.from([
    0x49, 0x49, 0x2a, 0x00, 0x08, 0x00, 0x00, 0x00, 0x01, 0x00, 0x25, 0x88, 0x04, 0x00, 0x01, 0x00,
    0x00, 0x00, 0x1a, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
  ]);
  const payload = Buffer.concat([
    Buffer.from('Exif\0\0', 'latin1'),
    tiff,
    Buffer.from('GPS36.8065N10.1815E'),
  ]);
  const length = Buffer.alloc(2);
  length.writeUInt16BE(payload.length + 2);
  return Buffer.concat([
    jpeg.subarray(0, 2),
    Buffer.from([0xff, 0xe1]),
    length,
    payload,
    jpeg.subarray(2),
  ]);
}

test.describe('mobile app photos (MOB-04)', () => {
  test('camera: the photo appears in the grid and reaches the storage without its EXIF data', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    const api = await fakeListingApi(page, [draft()]);
    await page.goto('/fr');
    const photo = await jpegWithGps(page, 3000, 4000);
    expect(photo.includes(Buffer.from('Exif'))).toBe(true);
    const webPath = await servePhoto(page, 'photo-1.jpg', photo);
    await fakeNativeApp(page, { takePhoto: { webPath } });

    await page.goto(`/fr/publish/${LISTING_ID}/photos`);
    await expect(page.getByTestId('photo-input')).toHaveCount(0);
    await page.getByTestId('take-photo').click();

    const tiles = page.getByTestId('photo-tile');
    await expect(tiles).toHaveCount(1);
    await expect(tiles.first()).toContainText('Couverture');
    await expect.poll(() => api.uploads.size).toBe(1);
    const sent = [...api.uploads.values()][0];
    expect(sent.subarray(0, 2)).toEqual(Buffer.from([0xff, 0xd8]));
    expect(sent.includes(Buffer.from('Exif'))).toBe(false);
    expect(sent.includes(Buffer.from('GPS36'))).toBe(false);
    const size = await page.evaluate(async (base64) => {
      const bytes = Uint8Array.from(atob(base64), (char) => char.charCodeAt(0));
      const bitmap = await createImageBitmap(new Blob([bytes]));
      return { width: bitmap.width, height: bitmap.height };
    }, sent.toString('base64'));
    expect(size).toEqual({ width: 1536, height: 2048 });
  });

  test('camera refused: how to allow it is shown, and the gallery still works', async ({
    page,
  }) => {
    await fakeAccountApi(page, { signedIn: true });
    const api = await fakeListingApi(page, [draft()]);
    await page.goto('/fr');
    const first = await servePhoto(page, 'a.jpg', await jpegWithGps(page, 800, 600));
    const second = await servePhoto(page, 'b.jpg', await jpegWithGps(page, 600, 800));
    await fakeNativeApp(page, {
      permission: 'denied',
      chooseFromGallery: { webPaths: [first, second] },
    });

    await page.goto(`/fr/publish/${LISTING_ID}/photos`);
    await page.getByTestId('take-photo').click();

    await expect(page.getByTestId('photo-source-problem')).toContainText(
      "Soukly n'a pas accès à l'appareil photo.",
    );
    await expect(page.getByTestId('photo-source-problem')).toContainText(
      'Paramètres du téléphone > Applications > Soukly > Autorisations.',
    );

    await page.getByTestId('choose-from-gallery').click();
    await expect(page.getByTestId('photo-tile')).toHaveCount(2);
    await expect(page.getByTestId('photo-source-problem')).toHaveCount(0);
    await expect.poll(() => api.uploads.size).toBe(2);
  });
});
