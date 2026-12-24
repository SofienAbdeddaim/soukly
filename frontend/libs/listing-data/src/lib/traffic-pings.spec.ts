import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  TRAFFIC_PING_INTERVAL_MS,
  TRAFFIC_PINGS_URL,
  TRAFFIC_PLATFORM,
  TrafficPings,
  trafficSource,
} from './traffic-pings';
import { VISITOR_STORAGE_KEY } from './visitor-id';

const VISITOR = '9b2f4c1e-7a3d-4e8b-9c0a-1f2e3d4c5b6a';

function fakeDocument(href: string, referrer = ''): Document {
  return { location: { href }, referrer } as unknown as Document;
}

describe('TrafficPings', () => {
  let http: HttpTestingController;

  function setUp(platform: 'web' | 'app' = 'web') {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: TRAFFIC_PLATFORM, useValue: platform },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  }

  beforeEach(() => {
    vi.useFakeTimers();
    localStorage.setItem(VISITOR_STORAGE_KEY, VISITOR);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
    localStorage.clear();
  });

  it('pings at start then every minute, with the visitor id and no account', () => {
    setUp();
    const pings = TestBed.inject(TrafficPings);
    pings.start();
    pings.start();

    const first = http.expectOne(TRAFFIC_PINGS_URL);
    expect(first.request.method).toBe('POST');
    expect(first.request.body).toEqual(
      expect.objectContaining({ visitorId: VISITOR, platform: 'web', source: 'direct' }),
    );
    expect(['mobile', 'desktop']).toContain(first.request.body.device);
    expect(first.request.headers.has('Authorization')).toBe(false);
    first.flush(null, { status: 204, statusText: 'No Content' });

    vi.advanceTimersByTime(TRAFFIC_PING_INTERVAL_MS);
    http.expectOne(TRAFFIC_PINGS_URL).flush(null, { status: 500, statusText: 'Error' });
    vi.advanceTimersByTime(TRAFFIC_PING_INTERVAL_MS);
    http.expectOne(TRAFFIC_PINGS_URL).flush(null, { status: 204, statusText: 'No Content' });
  });

  it('tells the app apart', () => {
    setUp('app');
    TestBed.inject(TrafficPings).start();
    expect(http.expectOne(TRAFFIC_PINGS_URL).request.body.platform).toBe('app');
  });
});

describe('trafficSource', () => {
  it('reads the utm_source and the Facebook click id first', () => {
    expect(trafficSource(fakeDocument('https://soukly.tn/fr?fbclid=abc'))).toBe('facebook');
    expect(trafficSource(fakeDocument('https://soukly.tn/fr?utm_source=ig'))).toBe('instagram');
    expect(trafficSource(fakeDocument('https://soukly.tn/fr?utm_source=google'))).toBe('google');
    expect(trafficSource(fakeDocument('https://soukly.tn/fr?utm_source=newsletter'))).toBe('other');
  });

  it('else the referring site, and direct without one or from Soukly itself', () => {
    const page = 'https://soukly.tn/fr/listings/42';
    expect(trafficSource(fakeDocument(page, 'https://l.facebook.com/'))).toBe('facebook');
    expect(trafficSource(fakeDocument(page, 'https://www.instagram.com/'))).toBe('instagram');
    expect(trafficSource(fakeDocument(page, 'https://www.google.com.tn/'))).toBe('google');
    expect(trafficSource(fakeDocument(page, 'https://www.tayara.tn/'))).toBe('other');
    expect(trafficSource(fakeDocument(page, 'https://soukly.tn/fr'))).toBe('direct');
    expect(trafficSource(fakeDocument(page))).toBe('direct');
  });
});
