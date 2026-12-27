import { InjectionToken } from '@angular/core';

/**
 * What a native source gave back: photos reduced on the device (at most 2048 px, JPEG), nothing
 * because the member closed the camera or the gallery, a permission the member refused, or an
 * error of the device. The photos are given back at once, so that their tiles show while
 * `prepare` (when given) makes the file that is sent, without metadata, during the upload;
 * without `prepare` they are sent as they are.
 */
export type PhotoPick =
  | { status: 'picked'; files: File[]; prepare?: (file: File) => Promise<Blob> }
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
