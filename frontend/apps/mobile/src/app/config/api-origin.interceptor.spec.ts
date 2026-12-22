import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PUBLIC_ORIGIN } from '@soukly/i18n';
import { apiOriginInterceptor } from './api-origin.interceptor';

describe('apiOriginInterceptor', () => {
  function setup(origin: string) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([apiOriginInterceptor])),
        provideHttpClientTesting(),
        { provide: PUBLIC_ORIGIN, useValue: origin },
      ],
    });
    return { http: TestBed.inject(HttpClient), backend: TestBed.inject(HttpTestingController) };
  }

  it('sends the API calls to the web site', () => {
    const { http, backend } = setup('https://soukly.example');

    http.get('/api/listings?q=golf').subscribe();
    http.get('/api').subscribe();

    backend.expectOne('https://soukly.example/api/listings?q=golf').flush([]);
    backend.expectOne('https://soukly.example/api').flush({});
  });

  it('leaves the bundled files and other origins alone', () => {
    const { http, backend } = setup('https://soukly.example');

    http.get('/i18n/fr.json').subscribe();
    http.get('/apiary').subscribe();
    http.get('https://photos.example/a.webp').subscribe();

    backend.expectOne('/i18n/fr.json').flush({});
    backend.expectOne('/apiary').flush({});
    backend.expectOne('https://photos.example/a.webp').flush({});
  });

  it('changes nothing when the app runs on the origin of the site (dev server)', () => {
    const { http, backend } = setup(location.origin);

    http.get('/api/listings').subscribe();

    backend.expectOne('/api/listings').flush([]);
  });
});
