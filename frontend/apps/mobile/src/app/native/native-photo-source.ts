import {
  MAX_DEVICE_PHOTO_SIDE,
  PhotoPick,
  PhotoSource,
  reencodeAsJpeg,
} from '@soukly/listing-data';
import { NativeBridge } from './native-bridge';

/** Error codes of @capacitor/camera (README, "Errors"). */
const CAMERA_DENIED = 'OS-PLUG-CAMR-0003';
const GALLERY_DENIED = 'OS-PLUG-CAMR-0005';
const CANCELLED = new Set(['OS-PLUG-CAMR-0006', 'OS-PLUG-CAMR-0020']);

/** Reads a photo written by the plugin (a `webPath` of the web view) as a blob. */
export type PhotoReader = (webPath: string) => Promise<Blob>;

const readWithFetch: PhotoReader = async (webPath) => {
  const response = await fetch(webPath);
  if (!response.ok) {
    throw new Error(`Photo unreadable: ${response.status}`);
  }
  return response.blob();
};

let counter = 0;

/**
 * Camera and gallery of the phone for the photo step (MOB-04). The plugin reduces each photo to
 * fit in 2048 × 2048, then the app exports it once more as JPEG 0.85 on a canvas: that drops
 * every metadata of the original (EXIF location included) before the presigned upload of ANN-02.
 * The photos are given back as soon as they are read, and exported again by `prepare` during
 * their upload, so that their tiles show at once instead of after the export (a few seconds on a
 * phone). The files of the plugin stay in the cache of the app, never in the gallery.
 */
export class NativePhotoSource implements PhotoSource {
  constructor(
    private readonly native: NativeBridge,
    private readonly read: PhotoReader = readWithFetch,
    private readonly reencode: (blob: Blob) => Promise<Blob> = (blob) => reencodeAsJpeg(blob),
  ) {}

  get platform(): 'android' | 'ios' {
    return this.native.platform();
  }

  async takePhoto(): Promise<PhotoPick> {
    try {
      // Checked first: once refused, iOS never shows its prompt again.
      if ((await this.native.cameraPermission()) === 'denied') {
        return { status: 'denied' };
      }
      return await this.prepare([await this.native.takePhoto(MAX_DEVICE_PHOTO_SIDE)]);
    } catch (error) {
      return outcome(error, CAMERA_DENIED);
    }
  }

  async chooseFromGallery(limit: number): Promise<PhotoPick> {
    try {
      const paths = await this.native.chooseFromGallery(MAX_DEVICE_PHOTO_SIDE, limit);
      return paths.length ? await this.prepare(paths) : { status: 'cancelled' };
    } catch (error) {
      return outcome(error, GALLERY_DENIED);
    }
  }

  private async prepare(paths: string[]): Promise<PhotoPick> {
    const files: File[] = [];
    for (const path of paths) {
      const photo = await this.read(path);
      files.push(new File([photo], `photo-${++counter}.jpg`, { type: 'image/jpeg' }));
    }
    return { status: 'picked', files, prepare: (file) => this.reencode(file) };
  }
}

function outcome(error: unknown, denied: string): PhotoPick {
  const code = (error as { code?: unknown } | null)?.code;
  if (code === denied) {
    return { status: 'denied' };
  }
  if (typeof code === 'string' && CANCELLED.has(code)) {
    return { status: 'cancelled' };
  }
  return { status: 'failed' };
}
