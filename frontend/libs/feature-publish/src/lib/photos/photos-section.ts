import { CdkDrag, CdkDragDrop, CdkDropList } from '@angular/cdk/drag-drop';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  ElementRef,
  inject,
  Injector,
  signal,
  viewChild,
} from '@angular/core';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideCamera, LucideImages, LucidePlus } from '@lucide/angular';
import {
  MAX_PHOTOS,
  PHOTO_SOURCE,
  PHOTO_TYPES,
  PhotoPick,
  PhotoSource,
} from '@soukly/listing-data';
import { UiAlert, UiPhotoTile } from '@soukly/ui';
import { DraftStore } from '../draft/draft-store';
import { PhotoItem, PhotoUploads } from './photo-uploads';

/**
 * Photos of a listing, shown by step 2 of the form (ANN-04) and by the edit page of a published
 * listing (ANN-05): up to 10 photos, uploaded as soon as they are chosen.
 * Reordered by drag and drop (long press on a touch screen) or, with the keyboard, with the
 * "move before / after" buttons of each tile; the first photo is the cover. Every change is
 * applied at once by the photo endpoints (ANN-02), on the edit page too; a listing that was
 * published keeps at least one photo.
 * In the mobile app (MOB-04) the add tile becomes two: "Take a photo" and "Choose from gallery",
 * with the permission prompts of the phone; a refused permission is explained and the other
 * source still works.
 */
@Component({
  selector: 'app-photos-section',
  imports: [
    CdkDrag,
    CdkDropList,
    TranslocoPipe,
    LucideCamera,
    LucideImages,
    LucidePlus,
    UiAlert,
    UiPhotoTile,
  ],
  providers: [PhotoUploads],
  templateUrl: './photos-section.html',
  styleUrls: ['../shared/step-page.css', './photos-section.css'],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PhotosSection {
  private readonly store = inject(DraftStore);
  protected readonly photos = inject(PhotoUploads);
  private readonly injector = inject(Injector);
  private readonly element = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  private readonly fileInput = viewChild<ElementRef<HTMLInputElement>>('fileInput');
  /** The camera and the gallery of the phone in the app; null on the web (file input). */
  protected readonly source = inject(PHOTO_SOURCE);

  protected readonly max = MAX_PHOTOS;
  protected readonly accept = PHOTO_TYPES.join(',');
  protected readonly dragDelay = { touch: 300, mouse: 0 };
  /** New place (from 1) of a moved photo, announced by the polite live region. */
  protected readonly movedTo = signal<number | null>(null);
  /** Why the page could not go on: no photo, or uploads still running. */
  protected readonly blocked = signal<'need-one' | 'wait' | null>(null);
  /** Why the last native pick gave nothing: a permission refused, or an error of the device. */
  protected readonly sourceProblem = signal<'denied-camera' | 'denied-gallery' | 'failed' | null>(
    null,
  );
  /** True while the camera or the gallery is open, so that a second tap opens nothing. */
  protected readonly picking = signal(false);

  constructor() {
    const listing = this.store.listing();
    if (listing) {
      this.photos.init(listing.id, listing.photos);
    }
  }

  protected chooseFiles(): void {
    this.fileInput()?.nativeElement.click();
  }

  protected takePhoto(): Promise<void> {
    return this.pickWith('denied-camera', (source) => source.takePhoto());
  }

  protected chooseFromGallery(): Promise<void> {
    const room = Math.max(1, this.max - this.photos.items().length);
    return this.pickWith('denied-gallery', (source) => source.chooseFromGallery(room));
  }

  private async pickWith(
    denied: 'denied-camera' | 'denied-gallery',
    open: (source: PhotoSource) => Promise<PhotoPick>,
  ): Promise<void> {
    if (!this.source || this.picking()) {
      return;
    }
    this.picking.set(true);
    try {
      const pick = await open(this.source);
      if (pick.status === 'picked') {
        this.sourceProblem.set(null);
        this.blocked.set(null);
        this.photos.add(pick.files, true);
      } else if (pick.status === 'denied') {
        this.sourceProblem.set(denied);
      } else if (pick.status === 'failed') {
        this.sourceProblem.set('failed');
      }
    } finally {
      this.picking.set(false);
    }
  }

  protected picked(event: Event): void {
    const input = event.target as HTMLInputElement;
    const files = [...(input.files ?? [])];
    // Emptied so that choosing the same file again fires a new change.
    input.value = '';
    this.blocked.set(null);
    this.photos.add(files);
  }

  protected async remove(item: PhotoItem): Promise<void> {
    await this.photos.remove(item.key);
    afterNextRender(
      () =>
        this.element
          .querySelector<HTMLElement>('[data-testid=add-photos], [data-testid=take-photo]')
          ?.focus(),
      {
        injector: this.injector,
      },
    );
  }

  protected async move(item: PhotoItem, offset: -1 | 1, button: 'before' | 'after'): Promise<void> {
    const from = this.photos.ready().findIndex((ready) => ready.key === item.key);
    const order = this.photos.move(item.key, offset);
    this.announce(from + offset);
    // The tile was moved in the page, which loses the focus: put it back on the same button.
    afterNextRender(
      () => {
        const tile = this.element.querySelector(`[data-key="${item.key}"]`);
        const buttons = tile?.querySelectorAll<HTMLButtonElement>('.ui-photo-tile__move');
        const target = buttons?.[button === 'before' ? 0 : 1];
        (target && !target.disabled ? target : buttons?.[button === 'before' ? 1 : 0])?.focus();
      },
      { injector: this.injector },
    );
    await order;
  }

  protected dropped(event: CdkDragDrop<PhotoItem[]>): void {
    const last = this.photos.ready().length - 1;
    const to = Math.min(event.currentIndex, last);
    if (event.previousIndex <= last && to !== event.previousIndex) {
      void this.photos.reorder(event.previousIndex, to);
      this.announce(to);
    }
  }

  /**
   * Whether the page may go on: at least one READY photo and no upload running. Otherwise the
   * reason is shown under the photos.
   */
  check(): boolean {
    if (this.photos.uploading()) {
      this.blocked.set('wait');
      return false;
    }
    if (!this.photos.ready().length) {
      this.blocked.set('need-one');
      return false;
    }
    this.blocked.set(null);
    return true;
  }

  private announce(index: number): void {
    this.movedTo.set(index + 1);
  }
}
