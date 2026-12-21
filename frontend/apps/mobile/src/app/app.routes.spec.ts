import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { rootI18nTesting } from '@soukly/layout/testing';
import { appRoutes } from './app.routes';

describe('appRoutes', () => {
  async function open(url: string) {
    TestBed.configureTestingModule({
      imports: [rootI18nTesting()],
      providers: [provideRouter(appRoutes), provideHttpClient(), provideHttpClientTesting()],
    });
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    return { harness, router: TestBed.inject(Router) };
  }

  it(
    'shows the 404 page under the language prefix when no page matches',
    { timeout: 30_000 },
    async () => {
      const { harness, router } = await open('/fr/nowhere');

      expect(router.url).toBe('/fr/nowhere');
      expect(
        (harness.routeNativeElement as HTMLElement).querySelector('[data-testid=not-found]'),
      ).not.toBeNull();
    },
  );
});
