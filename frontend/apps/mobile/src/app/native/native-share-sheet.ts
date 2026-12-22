import { inject, Injectable } from '@angular/core';
import { ShareContent, ShareOutcome, ShareSheet } from '@soukly/social-data';
import { NativeBridge } from './native-bridge';

/**
 * "Share" on a listing (MOB-07): the native share sheet of the phone on a device, with the title,
 * the price and the public address of the listing; the web behaviour in a browser.
 */
@Injectable()
export class NativeShareSheet extends ShareSheet {
  private readonly native = inject(NativeBridge);

  override async share(content: ShareContent): Promise<ShareOutcome> {
    if (!this.native.isNative()) {
      return super.share(content);
    }
    await this.native.share(content);
    return 'shown';
  }
}
