import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { TRAFFIC_PLATFORM } from '../traffic-pings';
import { ConsentStore } from './consent';
import { listingParams, META_PIXEL_SCRIPT_URL, MetaPixel, searchParams } from './meta-pixel';
import { RUNTIME_CONFIG_URL } from './runtime-config';

type FbqWindow = Window & { fbq?: { queue: unknown[][] }; _fbq?: unknown };

function queue(): unknown[][] {
  return (window as FbqWindow).fbq?.queue ?? [];
}

function pixelScripts(): HTMLScriptElement[] {
  return Array.from(document.querySelectorAll<HTMLScriptElement>('script')).filter(
    (script) => script.src === META_PIXEL_SCRIPT_URL,
  );
}

describe('MetaPixel', () => {
  let http: HttpTestingController;

  function setUp(platform: 'web' | 'app' = 'web') {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: '**', children: [] }]),
        { provide: TRAFFIC_PLATFORM, useValue: platform },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    return { pixel: TestBed.inject(MetaPixel), consent: TestBed.inject(ConsentStore) };
  }

  function flush(): void {
    TestBed.inject(ApplicationRef).tick();
  }

  afterEach(() => {
    http.verify();
    delete (window as FbqWindow).fbq;
    delete (window as FbqWindow)._fbq;
    pixelScripts().forEach((script) => script.remove());
    document.cookie = 'soukly_consent=; Path=/; Max-Age=0';
  });

  it('requests nothing from Meta before the visitor accepts', () => {
    const { pixel } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush({ metaPixelId: '1234567890' });
    flush();

    pixel.track('ViewContent', { content_ids: ['a'] });

    expect(pixelScripts()).toHaveLength(0);
    expect((window as FbqWindow).fbq).toBeUndefined();
    expect(pixel.active()).toBe(false);
  });

  it('loads the Pixel after "Accept", then sends the page view and the events', () => {
    const { pixel, consent } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush({ metaPixelId: '1234567890' });
    consent.accept();
    flush();
    pixel.track(
      'ViewContent',
      listingParams({ id: 'l-1', categoryCode: 'vehicles.cars', price: 43500 }),
    );
    pixel.trackCustom('PublishListing', { content_category: 'vehicles.cars' });

    expect(pixelScripts()).toHaveLength(1);
    expect(queue()).toEqual([
      ['init', '1234567890'],
      ['track', 'PageView'],
      [
        'track',
        'ViewContent',
        {
          content_ids: ['l-1'],
          content_type: 'product',
          content_category: 'vehicles.cars',
          value: 43500,
          currency: 'TND',
        },
      ],
      ['trackCustom', 'PublishListing', { content_category: 'vehicles.cars' }],
    ]);
  });

  it('sends a page view on every navigation while active', async () => {
    const { pixel, consent } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush({ metaPixelId: '1234567890' });
    consent.accept();
    flush();

    await TestBed.inject(Router).navigateByUrl('/fr/search');

    expect(
      queue().filter(([method, event]) => method === 'track' && event === 'PageView'),
    ).toHaveLength(2);
  });

  it('revokes and sends nothing more once consent is withdrawn', () => {
    const { pixel, consent } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush({ metaPixelId: '1234567890' });
    consent.accept();
    flush();

    consent.refuse();
    flush();
    pixel.track('Contact');

    expect(queue().at(-1)).toEqual(['consent', 'revoke']);
    expect(pixel.active()).toBe(false);
  });

  it('stays off without a valid Pixel id, even after "Accept"', () => {
    const { pixel, consent } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush({ metaPixelId: 'not-an-id' });
    consent.accept();
    flush();

    expect(pixel.pixelId()).toBe('');
    expect(pixelScripts()).toHaveLength(0);
  });

  it('stays off when the runtime configuration is missing (local dev)', () => {
    const { pixel } = setUp();
    pixel.start();
    http.expectOne(RUNTIME_CONFIG_URL).flush('', { status: 404, statusText: 'Not Found' });

    expect(pixel.pixelId()).toBe('');
  });

  it('never runs in the mobile app', () => {
    const { pixel } = setUp('app');
    pixel.start();

    http.expectNone(RUNTIME_CONFIG_URL);
  });
});

describe('Pixel parameters', () => {
  it('keeps the text of a search only when it holds no digit', () => {
    expect(searchParams('golf 7', 'vehicles.cars')).toEqual({ content_category: 'vehicles.cars' });
    expect(searchParams('رقم ٢٠', null)).toEqual({});
    expect(searchParams(' golf diesel ', null)).toEqual({ search_string: 'golf diesel' });
  });

  it('leaves out the value of a listing on quote', () => {
    expect(listingParams({ id: 'l-2', categoryCode: 'services.repairs', price: null })).toEqual({
      content_ids: ['l-2'],
      content_type: 'product',
      content_category: 'services.repairs',
    });
  });
});
