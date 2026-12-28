import { HttpErrorResponse } from '@angular/common/http';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import { ProApi, ProShop } from '@soukly/listing-data';
import { Observable, of, throwError } from 'rxjs';
import { card, catalogI18n, catalogProviders, FakeSearchApi } from '../testing/catalog-testing';
import { initials, ShopPage } from './shop-page';

const settle = () => new Promise((resolve) => setTimeout(resolve));

const text = (element: Element | null | undefined) =>
  element?.textContent?.replace(/\s+/gu, ' ').trim() ?? '';

function shop(overrides: Partial<ProShop> = {}): ProShop {
  return {
    slug: 'auto-sfax',
    businessName: 'Auto Sfax',
    businessType: 'CAR_DEALER',
    governorateCode: 'sfax',
    delegationCode: 'sfax.sakiet-ezzit',
    logoUrl: null,
    description: 'Voitures d’occasion révisées.',
    openingHours: 'Lun–Sam 9h–18h',
    websiteUrl: 'https://auto-sfax.tn',
    facebookUrl: null,
    verified: true,
    memberSince: '2026-03',
    phoneVerified: true,
    ...overrides,
  };
}

describe('ShopPage', () => {
  let search: FakeSearchApi;
  const authenticated = signal(false);

  async function open(
    url: string,
    options: { lang?: 'fr' | 'ar'; signedIn?: boolean; answer?: () => Observable<ProShop> } = {},
  ) {
    search = new FakeSearchApi();
    authenticated.set(options.signedIn ?? false);
    const answer = options.answer ?? (() => of(shop()));
    TestBed.configureTestingModule({
      imports: [catalogI18n(options.lang)],
      providers: [
        provideRouter([{ path: ':lang/pro/:slug', component: ShopPage }]),
        ...catalogProviders(search),
        { provide: ProApi, useValue: { shop: answer } },
        {
          provide: AuthService,
          useValue: { isAuthenticated: authenticated, user: signal(null) },
        },
      ],
    });
    TestBed.inject(LocaleService).use(options.lang ?? 'fr');
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    await settle();
    harness.detectChanges();
    return { harness, element: harness.routeNativeElement as HTMLElement };
  }

  /** Answers the list request (`limit` 24) and the newest-listing request (`limit` 1). */
  async function answerSearches(harness: RouterTestingHarness, count: number, next?: string) {
    for (const request of [...search.requests]) {
      if (request.answer.observed) {
        const items = Array.from({ length: request.params['limit'] === 1 ? 1 : count }, (_, i) =>
          card(i + 1),
        );
        request.answer.next({ items, total: count, nextCursor: next });
        request.answer.complete();
      }
    }
    await settle();
    harness.detectChanges();
  }

  it('shows the header of the shop, its badge and its listings', async () => {
    const { harness, element } = await open('/fr/pro/auto-sfax');
    await answerSearches(harness, 3);

    expect(text(element.querySelector('[data-testid="shop-name"]'))).toBe('Auto Sfax');
    expect(text(element.querySelector('[data-testid="shop-verified"]'))).toBe('Pro vérifié');
    expect(text(element.querySelector('[data-testid="shop-phone-verified"]'))).toBe(
      'Téléphone vérifié',
    );
    const header = text(element.querySelector('[data-testid="shop-header"]'));
    expect(header).toContain('Concessionnaire auto');
    expect(header).toContain('Sfax, Sakiet Ezzit');
    expect(header).toContain('Membre depuis mars 2026');
    expect(text(element.querySelector('[data-testid="shop-count"]'))).toBe('3 annonces');
    expect(element.querySelectorAll('[data-testid="listings"] li')).toHaveLength(3);
    expect(search.requests[0].params).toMatchObject({ seller: 'auto-sfax', sort: 'recent' });
    expect(TestBed.inject(Title).getTitle()).toBe('Auto Sfax · Boutique pro · Soukly');
    const website = element.querySelector<HTMLAnchorElement>('.shop__facts a');
    expect(website?.rel).toContain('noopener');
  });

  it('has no badge before the check, and writes through the newest listing', async () => {
    const { harness, element } = await open('/fr/pro/auto-sfax', {
      answer: () => of(shop({ verified: false, phoneVerified: false })),
    });
    await answerSearches(harness, 2);

    expect(element.querySelector('[data-testid="shop-verified"]')).toBeNull();
    expect(element.querySelector('[data-testid="shop-phone-verified"]')).toBeNull();
    const write = element.querySelector<HTMLAnchorElement>('[data-testid="shop-write"]');
    expect(write?.getAttribute('href')).toContain('/fr/account/login');
    expect(decodeURIComponent(write?.getAttribute('href') ?? '')).toContain(
      `/fr/listings/${card(1).id}`,
    );
  });

  it('sends the filters in the URL and to the search', async () => {
    const { harness, element } = await open('/fr/pro/auto-sfax?category=vehicles&sort=price-asc');
    await answerSearches(harness, 1);

    expect(search.requests[0].params).toMatchObject({ category: 'vehicles', sort: 'price-asc' });
    const input = element.querySelector<HTMLInputElement>('input[name="priceMax"]')!;
    input.value = '40000';
    element.querySelector<HTMLFormElement>('[data-testid="shop-filters"]')!.requestSubmit();
    await settle();

    expect(TestBed.inject(Router).url).toBe(
      '/fr/pro/auto-sfax?category=vehicles&sort=price-asc&priceMax=40000',
    );
    expect(search.last().params).toMatchObject({ priceMax: '40000' });
  });

  it('loads the next page with the cursor', async () => {
    const { harness, element } = await open('/fr/pro/auto-sfax');
    await answerSearches(harness, 24, 'next-cursor');

    element.querySelector<HTMLButtonElement>('[data-testid="shop-more"]')!.click();
    expect(search.last().params).toMatchObject({ cursor: 'next-cursor' });
  });

  it('says when the shop is closed or unknown', async () => {
    const closed = await open('/ar/pro/auto-sfax', {
      lang: 'ar',
      answer: () => throwError(() => new HttpErrorResponse({ status: 410 })),
    });
    expect(text(closed.element.querySelector('[data-testid="shop-gone"]'))).toContain(
      'هذا المحلّ مغلق',
    );

    TestBed.resetTestingModule();
    const unknown = await open('/fr/pro/nope', {
      answer: () => throwError(() => new HttpErrorResponse({ status: 404 })),
    });
    expect(unknown.element.querySelector('[data-testid="shop-not-found"]')).not.toBeNull();
  });

  it('takes the first letters of the business name for a shop without logo', () => {
    expect(initials('auto sfax motors', 'fr')).toBe('AS');
    expect(initials('معرض صفاقس', 'ar')).toBe('مص');
  });
});
