import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  signal,
  untracked,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  LucideClock,
  LucideGlobe,
  LucideMapPin,
  LucideMessageCircle,
  LucidePhone,
  UiAlert,
  UiButton,
  UiPhoneVerified,
  UiProBadge,
  UiSkeleton,
} from '@soukly/ui';
import { AuthService } from '@soukly/auth';
import { LocaleService, LocalePathPipe } from '@soukly/i18n';
import {
  labelOf,
  ProApi,
  ProShop,
  SEARCH_PAGE_SIZE,
  SearchApi,
  SearchCard,
  SearchParams,
} from '@soukly/listing-data';
import { firstValueFrom, map } from 'rxjs';
import { contactLoginUrl, CONTACT_PARAM, listingPath } from '../detail/contact-links';
import { sellerView } from '../detail/listing-page-view';
import { CatalogReferentials } from '../shared/catalog-referentials';
import { ListingList } from '../shared/listing-list/listing-list';
import { PageMeta } from '../shared/page-meta';
import { pluralKey } from '../shared/plural';
import { injectIsDesktop } from '../shared/viewport';

type ShopState = 'loading' | 'ready' | 'gone' | 'not-found' | 'error';

const SHOP_SORTS = ['recent', 'price-asc', 'price-desc'] as const;

/**
 * Shop page of a pro seller, `/{lang}/pro/{slug}` (PRO-01): logo, business name, type, place,
 * "Member since" and the "Verified pro" badge, then the published listings of the shop with the
 * category, price and sort filters of the search (in the URL, so that a link gives the same list).
 * "Write" and "Show the number" act on the newest listing of the shop, through its listing page
 * (CHAT-04, CATA-03). A shop whose pro went back to a private account answers 410: "closed".
 */
@Component({
  selector: 'app-shop-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideClock,
    LucideGlobe,
    LucideMapPin,
    LucideMessageCircle,
    LucidePhone,
    UiAlert,
    UiButton,
    UiPhoneVerified,
    UiProBadge,
    UiSkeleton,
    ListingList,
  ],
  templateUrl: './shop-page.html',
  styleUrl: './shop-page.css',
  providers: [PageMeta],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ShopPage {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly proApi = inject(ProApi);
  private readonly searchApi = inject(SearchApi);
  private readonly referentials = inject(CatalogReferentials);
  private readonly locale = inject(LocaleService);
  private readonly meta = inject(PageMeta);
  protected readonly auth = inject(AuthService);
  protected readonly desktop = injectIsDesktop();

  private readonly slug = toSignal(
    this.route.paramMap.pipe(map((params) => params.get('slug') ?? '')),
    {
      initialValue: '',
    },
  );
  private readonly query = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });

  protected readonly sorts = SHOP_SORTS;
  protected readonly state = signal<ShopState>('loading');
  protected readonly shop = signal<ProShop | null>(null);
  protected readonly items = signal<SearchCard[]>([]);
  protected readonly total = signal<number | null>(null);
  protected readonly nextCursor = signal<string | null>(null);
  protected readonly listingsLoading = signal(false);
  protected readonly listingsError = signal(false);
  /** Newest listing of the shop, for the contact buttons. */
  protected readonly newest = signal<string | null>(null);

  protected readonly category = computed(() => this.query().get('category') ?? '');
  protected readonly sort = computed(() => {
    const sort = this.query().get('sort');
    return (SHOP_SORTS as readonly string[]).includes(sort ?? '') ? (sort as string) : 'recent';
  });
  protected readonly priceMin = computed(() => this.query().get('priceMin') ?? '');
  protected readonly priceMax = computed(() => this.query().get('priceMax') ?? '');

  protected readonly families = computed(() => {
    const lang = this.locale.lang();
    return this.referentials.families().map((family) => ({
      code: family.code,
      label: labelOf(family.label, lang),
    }));
  });

  protected readonly view = computed(() => {
    const shop = this.shop();
    if (!shop) {
      return null;
    }
    const lang = this.locale.lang();
    const locale = this.locale.intlLocale();
    const governorate = this.referentials
      .governorates()
      .find((g) => g.code === shop.governorateCode);
    const delegation = this.referentials
      .delegations()
      [shop.governorateCode]?.find((d) => d.code === shop.delegationCode);
    const since = sellerView(
      { id: '', displayName: shop.businessName, memberSince: shop.memberSince },
      locale,
    );
    return {
      ...shop,
      initials: initials(shop.businessName, locale),
      typeKey: `catalog.pro.types.${shop.businessType}`,
      place: [governorate, delegation]
        .filter((part) => !!part)
        .map((part) => labelOf(part!.label, lang))
        .join(', '),
      memberSince: since.memberSince,
    };
  });

  protected readonly countLabel = computed(() => {
    const total = this.total();
    if (total === null) {
      return null;
    }
    const locale = this.locale.intlLocale();
    return {
      key: pluralKey('catalog.pro.count', total, locale),
      count: new Intl.NumberFormat(`${locale}-u-nu-latn`).format(total),
    };
  });

  protected readonly writeLink = computed(() => this.contactLink('message'));
  protected readonly numberLink = computed(() => this.contactLink('number'));

  constructor() {
    void this.referentials.loadBasics();
    effect(() => {
      const slug = this.slug();
      untracked(() => void this.loadShop(slug));
    });
    effect(() => {
      const slug = this.slug();
      const params = this.searchParams();
      untracked(() => void this.loadListings(slug, params, null));
    });
    effect(() => {
      const shop = this.shop();
      if (shop) {
        untracked(() => {
          void this.referentials.loadDelegations(shop.governorateCode);
          this.meta.set('pro.seo.title', 'pro.seo.description', {
            name: shop.businessName,
          });
        });
      }
    });
  }

  protected applyFilters(event: Event): void {
    event.preventDefault();
    const form = event.target as HTMLFormElement;
    const data = new FormData(form);
    const value = (name: string) => {
      const text = String(data.get(name) ?? '').trim();
      return text === '' ? null : text;
    };
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: {
        category: value('category'),
        sort: value('sort') === 'recent' ? null : value('sort'),
        priceMin: digits(value('priceMin')),
        priceMax: digits(value('priceMax')),
      },
    });
  }

  protected more(): void {
    const cursor = this.nextCursor();
    if (cursor) {
      void this.loadListings(this.slug(), this.searchParams(), cursor);
    }
  }

  private searchParams(): SearchParams {
    return {
      seller: this.slug(),
      category: this.category() || null,
      sort: this.sort(),
      priceMin: digits(this.priceMin()),
      priceMax: digits(this.priceMax()),
      limit: SEARCH_PAGE_SIZE,
    };
  }

  private async loadShop(slug: string): Promise<void> {
    this.state.set('loading');
    try {
      const shop = await firstValueFrom(this.proApi.shop(slug));
      this.shop.set(shop);
      this.state.set('ready');
      const newest = await firstValueFrom(
        this.searchApi.search({ seller: slug, sort: 'recent', limit: 1 }),
      ).catch(() => null);
      this.newest.set(newest?.items[0]?.id ?? null);
    } catch (error) {
      this.shop.set(null);
      const status = error instanceof HttpErrorResponse ? error.status : 0;
      this.state.set(status === 410 ? 'gone' : status === 404 ? 'not-found' : 'error');
    }
  }

  private async loadListings(
    slug: string,
    params: SearchParams,
    cursor: string | null,
  ): Promise<void> {
    this.listingsLoading.set(true);
    this.listingsError.set(false);
    try {
      const page = await firstValueFrom(
        this.searchApi.search(cursor ? { ...params, cursor } : params),
      );
      if (slug !== this.slug()) {
        return;
      }
      this.items.update((items) => (cursor ? [...items, ...page.items] : page.items));
      if (!cursor) {
        this.total.set(page.total ?? null);
      }
      this.nextCursor.set(page.nextCursor ?? null);
    } catch {
      this.listingsError.set(true);
    } finally {
      this.listingsLoading.set(false);
    }
  }

  private contactLink(intent: 'message' | 'number'): string | null {
    const id = this.newest();
    if (!id) {
      return null;
    }
    const lang = this.locale.lang();
    return this.auth.isAuthenticated()
      ? `${listingPath(lang, id)}?${CONTACT_PARAM}=${intent === 'message' ? 'message' : '1'}`
      : contactLoginUrl(lang, id, intent);
  }
}

/** "AS" for "Auto Sfax": the first letters of the first two words. */
export function initials(name: string, locale: string): string {
  return name
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((word) => Array.from(word)[0] ?? '')
    .join('')
    .toLocaleUpperCase(locale);
}

function digits(value: string | null): string | null {
  return value && /^\d{1,9}$/.test(value) ? value : null;
}
