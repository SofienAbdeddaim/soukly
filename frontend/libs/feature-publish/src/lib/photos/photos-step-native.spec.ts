import { HttpTestingController } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { draftListing, PHOTO_SOURCE, PhotoPick, PhotoSource, TEST_ID } from '@soukly/listing-data';
import {
  loadDraft,
  publishI18nTesting,
  publishTestingProviders,
  settle,
} from '../testing/publish-testing';
import { PhotosStep } from './photos-step';

const PHOTOS = `/api/listings/${TEST_ID}/photos`;

/** The camera and the gallery of the app (MOB-04), answering what each test asks. */
function fakeSource(platform: 'android' | 'ios' = 'android') {
  return {
    platform,
    takePhoto: vi.fn<() => Promise<PhotoPick>>(),
    chooseFromGallery: vi.fn<(limit: number) => Promise<PhotoPick>>(),
  } satisfies PhotoSource;
}

function jpeg(name: string, bytes: number): File {
  return new File([new Uint8Array(bytes)], name, { type: 'image/jpeg' });
}

describe('PhotosStep in the app', () => {
  let http: HttpTestingController;

  async function setup(lang: 'fr' | 'ar' | 'en', source = fakeSource()) {
    TestBed.configureTestingModule({
      imports: [publishI18nTesting(lang)],
      providers: [...publishTestingProviders(), { provide: PHOTO_SOURCE, useValue: source }],
    });
    http = TestBed.inject(HttpTestingController);
    await loadDraft(draftListing({ photos: [] }));
    const fixture = TestBed.createComponent(PhotosStep);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const render = async () => {
      await settle();
      await fixture.whenStable();
    };
    const button = (testId: string) =>
      element.querySelector(`[data-testid=${testId}]`) as HTMLButtonElement;
    return { element, render, button, source };
  }

  afterEach(() => http.verify());

  it('offers the camera and the gallery instead of the file input', async () => {
    const { element, button } = await setup('fr');

    expect(button('take-photo').textContent).toContain('Prendre une photo');
    expect(button('choose-from-gallery').textContent).toContain('Choisir dans la galerie');
    expect(element.querySelector('[data-testid=add-photos]')).toBeNull();
    expect(element.querySelector('[data-testid=photo-input]')).toBeNull();
  });

  it('uploads a photo taken with the camera as it comes, already reduced', async () => {
    const { render, button, source } = await setup('fr');
    // Above the 5 MB the browser path refuses when it cannot decode: sent as it is here.
    source.takePhoto.mockResolvedValue({
      status: 'picked',
      files: [jpeg('photo-1.jpg', 6 * 1024 * 1024)],
    });

    button('take-photo').click();
    await render();

    const request = http.expectOne(PHOTOS);
    expect(request.request.body).toEqual({
      contentType: 'image/jpeg',
      sizeBytes: 6 * 1024 * 1024,
    });
  });

  it('shows the tile of a camera photo at once, and sends the file made by prepare', async () => {
    const { element, render, button, source } = await setup('fr');
    let finish: (blob: Blob) => void = () => undefined;
    const prepare = vi.fn(() => new Promise<Blob>((resolve) => (finish = resolve)));
    source.takePhoto.mockResolvedValue({
      status: 'picked',
      files: [jpeg('photo-1.jpg', 3000)],
      prepare,
    });

    button('take-photo').click();
    await render();

    expect(element.querySelectorAll('[data-testid=photo-tile]')).toHaveLength(1);
    expect(prepare).toHaveBeenCalledTimes(1);
    http.expectNone(PHOTOS);

    finish(new Blob([new Uint8Array(1200)], { type: 'image/jpeg' }));
    await render();

    expect(http.expectOne(PHOTOS).request.body).toEqual({
      contentType: 'image/jpeg',
      sizeBytes: 1200,
    });
  });

  it('removes a photo that could not be prepared, with a message, and sends nothing', async () => {
    const { element, render, button, source } = await setup('fr');
    source.takePhoto.mockResolvedValue({
      status: 'picked',
      files: [jpeg('photo-1.jpg', 3000)],
      prepare: () => Promise.reject(new Error('decode')),
    });

    button('take-photo').click();
    await render();

    http.expectNone(PHOTOS);
    expect(element.querySelectorAll('[data-testid=photo-tile]')).toHaveLength(0);
    expect(element.querySelector('[data-testid=photo-notice]')).not.toBeNull();
  });

  it('asks the gallery for the room left, at most 10 photos in all', async () => {
    const { render, button, source } = await setup('fr');
    source.chooseFromGallery.mockResolvedValue({ status: 'cancelled' });

    button('choose-from-gallery').click();
    await render();

    expect(source.chooseFromGallery).toHaveBeenCalledWith(10);
  });

  it('explains a refused camera, and the gallery still works', async () => {
    const { element, render, button, source } = await setup('fr');
    source.takePhoto.mockResolvedValue({ status: 'denied' });

    button('take-photo').click();
    await render();

    const problem = element.querySelector('[data-testid=photo-source-problem]')?.textContent;
    expect(problem).toContain("Soukly n'a pas accès à l'appareil photo.");
    expect(problem).toContain('Paramètres du téléphone > Applications > Soukly > Autorisations.');

    source.chooseFromGallery.mockResolvedValue({
      status: 'picked',
      files: [jpeg('photo-2.jpg', 1000), jpeg('photo-3.jpg', 1000)],
    });
    button('choose-from-gallery').click();
    await render();

    expect(element.querySelector('[data-testid=photo-source-problem]')).toBeNull();
    expect(element.querySelectorAll('[data-testid=photo-tile]')).toHaveLength(2);
    expect(http.match(PHOTOS)).toHaveLength(2);
  });

  it('shows the iPhone settings path in Arabic', async () => {
    const { element, render, button, source } = await setup('ar', fakeSource('ios'));
    source.chooseFromGallery.mockResolvedValue({ status: 'denied' });

    button('choose-from-gallery').click();
    await render();

    const problem = element.querySelector('[data-testid=photo-source-problem]')?.textContent;
    expect(problem).toContain('لا يملك Soukly إذنًا للوصول إلى صورك.');
    expect(problem).toContain('إعدادات iPhone > Soukly');
  });

  it('says nothing when the member closes the camera', async () => {
    const { element, render, button, source } = await setup('en');
    source.takePhoto.mockResolvedValue({ status: 'cancelled' });

    button('take-photo').click();
    await render();

    expect(element.querySelector('[data-testid=photo-source-problem]')).toBeNull();
    expect(button('take-photo').textContent).toContain('Take a photo');
  });
});
