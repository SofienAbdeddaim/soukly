import { InjectionToken } from '@angular/core';

/**
 * What a native source gave back: photos already reduced on the device (at most 2048 px, JPEG,
 * without metadata), nothing because the member closed the camera or the gallery, a permission
 * the member refused, or an error of the device.
 */
export type PhotoPick =
  | { status: 'picked'; files: File[] }
  | { status: 'cancelled' }
  | { status: 'denied' }
  | { status: 'failed' };

/**
 * Where the photos of a listing come from (MOB-04), used by the photo step of feature-publish.
 * Declared here, in a library the app loads eagerly, so that the mobile app can provide it in
 * its root injector while the publish pages stay lazy. On the web there is none
 * (`PHOTO_SOURCE` is null): the photo step opens the file input of the browser, and the photos
 * are reduced by `resizeForUpload`. The mobile app provides the camera and the gallery of the
 * phone, with their own permission prompts.
 */
export interface PhotoSource {
  /** Tells which settings path the page shows when a permission was refused. */
  readonly platform: 'android' | 'ios';
  takePhoto(): Promise<PhotoPick>;
  /** Several photos at once, `limit` at most. */
  chooseFromGallery(limit: number): Promise<PhotoPick>;
}

export const PHOTO_SOURCE = new InjectionToken<PhotoSource | null>('PHOTO_SOURCE', {
  providedIn: 'root',
  factory: () => null,
});
