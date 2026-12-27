import { NativeBridge } from './native-bridge';
import { NativePhotoSource } from './native-photo-source';

function fakeBridge(overrides: Partial<Record<keyof NativeBridge, unknown>> = {}) {
  return {
    platform: () => 'ios',
    cameraPermission: vi.fn(async () => 'granted'),
    takePhoto: vi.fn(async () => 'capacitor://localhost/_capacitor_file_/tmp/photo-1.jpg'),
    chooseFromGallery: vi.fn(async () => [
      'capacitor://localhost/_capacitor_file_/tmp/a.jpg',
      'capacitor://localhost/_capacitor_file_/tmp/b.jpg',
    ]),
    ...overrides,
  } as unknown as NativeBridge & {
    cameraPermission: ReturnType<typeof vi.fn>;
    takePhoto: ReturnType<typeof vi.fn>;
    chooseFromGallery: ReturnType<typeof vi.fn>;
  };
}

function pluginError(code: string): Error {
  return Object.assign(new Error('plugin'), { code });
}

describe('NativePhotoSource', () => {
  const read = vi.fn(async (path: string) => new Blob([path], { type: 'image/jpeg' }));
  const reencode = vi.fn(async () => new Blob(['clean-jpeg'], { type: 'image/jpeg' }));

  beforeEach(() => {
    read.mockClear();
    reencode.mockClear();
  });

  it('takes a photo reduced to 2048 px, given back at once, exported again as JPEG by prepare', async () => {
    const bridge = fakeBridge();
    const source = new NativePhotoSource(bridge, read, reencode);

    const pick = await source.takePhoto();

    expect(bridge.takePhoto).toHaveBeenCalledWith(2048);
    expect(read).toHaveBeenCalledWith('capacitor://localhost/_capacitor_file_/tmp/photo-1.jpg');
    // Not before the tile is shown: during the upload
    expect(reencode).not.toHaveBeenCalled();
    expect(pick.status).toBe('picked');
    if (pick.status !== 'picked' || !pick.prepare) {
      throw new Error('picked with prepare expected');
    }
    const [file] = pick.files;
    expect(file.type).toBe('image/jpeg');
    expect(file.name).toMatch(/^photo-\d+\.jpg$/);
    const sent = await pick.prepare(file);
    expect(reencode).toHaveBeenCalledWith(file);
    expect(sent.size).toBe('clean-jpeg'.length);
  });

  it('picks several photos from the gallery, within the room left', async () => {
    const bridge = fakeBridge();
    const source = new NativePhotoSource(bridge, read, reencode);

    const pick = await source.chooseFromGallery(4);

    expect(bridge.chooseFromGallery).toHaveBeenCalledWith(2048, 4);
    expect(pick.status === 'picked' && pick.files.length).toBe(2);
    expect(read).toHaveBeenCalledTimes(2);
  });

  it('does not open the camera once its permission was refused', async () => {
    const bridge = fakeBridge({ cameraPermission: vi.fn(async () => 'denied') });
    const source = new NativePhotoSource(bridge, read, reencode);

    expect(await source.takePhoto()).toEqual({ status: 'denied' });
    expect(bridge.takePhoto).not.toHaveBeenCalled();
  });

  it('reads the codes of the plugin: refused, cancelled, failed', async () => {
    const refused = new NativePhotoSource(
      fakeBridge({
        takePhoto: vi.fn(async () => Promise.reject(pluginError('OS-PLUG-CAMR-0003'))),
      }),
      read,
      reencode,
    );
    const cancelled = new NativePhotoSource(
      fakeBridge({
        chooseFromGallery: vi.fn(async () => Promise.reject(pluginError('OS-PLUG-CAMR-0020'))),
      }),
      read,
      reencode,
    );
    const galleryRefused = new NativePhotoSource(
      fakeBridge({
        chooseFromGallery: vi.fn(async () => Promise.reject(pluginError('OS-PLUG-CAMR-0005'))),
      }),
      read,
      reencode,
    );
    const broken = new NativePhotoSource(
      fakeBridge({
        takePhoto: vi.fn(async () => Promise.reject(pluginError('OS-PLUG-CAMR-0010'))),
      }),
      read,
      reencode,
    );

    expect(await refused.takePhoto()).toEqual({ status: 'denied' });
    expect(await cancelled.chooseFromGallery(10)).toEqual({ status: 'cancelled' });
    expect(await galleryRefused.chooseFromGallery(10)).toEqual({ status: 'denied' });
    expect(await broken.takePhoto()).toEqual({ status: 'failed' });
  });

  it('fails to prepare a photo that cannot be decoded, so that the original is never sent', async () => {
    const source = new NativePhotoSource(fakeBridge(), read, async () =>
      Promise.reject(new Error('decode')),
    );

    const pick = await source.takePhoto();

    expect(pick.status).toBe('picked');
    if (pick.status !== 'picked' || !pick.prepare) {
      throw new Error('picked with prepare expected');
    }
    await expect(pick.prepare(pick.files[0])).rejects.toThrow('decode');
  });

  it('tells the platform, for the settings path shown on a refusal', () => {
    expect(new NativePhotoSource(fakeBridge(), read, reencode).platform).toBe('ios');
  });
});
