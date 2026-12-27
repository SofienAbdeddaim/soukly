import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  DOCUMENT,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { NgTemplateOutlet } from '@angular/common';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import {
  LucideRefreshCw,
  UiAlert,
  UiButton,
  UiSkeleton,
  UiToggleGroup,
  UiToggleOption,
} from '@soukly/ui';
import { formatNumber, LocalePathPipe, LocaleService } from '@soukly/i18n';
import { labelOf, ReferentialsApi } from '@soukly/listing-data';
import { ProAccountApi } from '../pro/pro-account-api';
import { PageHeader } from '../shared/page-header';
import { DayCount, OwnerStats, OwnerStatsApi, StatsPeriod } from './owner-stats-api';

const PERIODS: readonly StatsPeriod[] = ['today', '7d', '30d', 'all'];

/** The figures are loaded again every minute while the page is visible ("Online now" moves). */
export const DASHBOARD_REFRESH_MS = 60_000;

/**
 * A row of a bar list: its label (a translation key, or a name of the referentials), its formatted
 * count and the length of its bar (%).
 */
interface Bar {
  labelKey: string | null;
  label: string;
  value: string;
  percent: number;
}

/** A day of the chart: its short label, and both bars in % of the highest value. */
interface ChartDay {
  label: string;
  visitors: number;
  visitorsLabel: string;
  posted: number;
  postedLabel: string;
}

/** A tile: translation keys of its label and of its hint, with the parameters of the hint. */
interface Tile {
  id: string;
  label: string;
  value: string;
  hint: string | null;
  hintParams: Record<string, string>;
  trend: 'up' | 'down' | null;
  /** Page the tile opens, under the account (`admin`), or none. */
  link?: string;
}

/**
 * Owner dashboard (`/{lang}/account/dashboard`): the figures of the site and of the app for the
 * owners of Soukly (`OWNER_EMAILS`), over today, 7 days, 30 days or all time. Each service answers
 * its own part: one that fails shows a message, the others still show.
 */
@Component({
  selector: 'app-dashboard-page',
  imports: [
    NgTemplateOutlet,
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideRefreshCw,
    UiAlert,
    UiButton,
    UiSkeleton,
    UiToggleGroup,
    PageHeader,
  ],
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardPage implements OnInit {
  private readonly api = inject(OwnerStatsApi);
  private readonly referentials = inject(ReferentialsApi);
  private readonly locale = inject(LocaleService);
  private readonly document = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);
  private readonly pros = inject(ProAccountApi);

  /** New pro profiles waiting for an owner, null until counted (or when they could not be). */
  protected readonly pendingPros = signal<number | null>(null);
  protected readonly period = signal<StatsPeriod>('7d');
  protected readonly state = signal<'loading' | 'ready'>('loading');
  protected readonly stats = signal<OwnerStats | null>(null);
  protected readonly updatedAt = signal<Date | null>(null);
  private readonly categoryLabels = signal<Map<string, string>>(new Map());
  private readonly governorateLabels = signal<Map<string, string>>(new Map());
  private loads = 0;

  /** Labels of the periods, translated by the template. */
  protected options(today: string, week: string, month: string, all: string): UiToggleOption[] {
    return PERIODS.map((value, index) => ({ value, label: [today, week, month, all][index] }));
  }

  /** Every service failed: one message instead of the figures. */
  protected readonly allFailed = computed(() => {
    const stats = this.stats();
    return !!stats && !stats.users && !stats.listings && !stats.messaging && !stats.social;
  });

  protected readonly updatedLabel = computed(() => {
    const at = this.updatedAt();
    return at
      ? new Intl.DateTimeFormat(this.locale.intlLocale(), {
          hour: '2-digit',
          minute: '2-digit',
          timeZone: 'Africa/Tunis',
        }).format(at)
      : '';
  });

  protected readonly tiles = computed<Tile[]>(() => {
    const stats = this.stats();
    if (!stats) {
      return [];
    }
    const { users, listings } = stats;
    const tiles: Tile[] = [];
    if (users) {
      tiles.push(
        this.tile('online', users.online.total, 'online-split', {
          web: this.number(users.online.web),
          app: this.number(users.online.app),
        }),
        this.compared('visitors', users.visitors.total, users.visitors.previousTotal),
        this.tile('app', users.app.devices, 'app-new', {
          count: this.number(users.app.newDevices),
        }),
      );
    }
    if (listings) {
      tiles.push(
        this.compared('posted', listings.posted, listings.previousPosted),
        this.tile('live', listings.live, 'expiring', { count: this.number(listings.expiringSoon) }),
      );
      // Reported listings waiting for a decision (ADM-01); absent from an older listing-service
      if (listings.openReports !== undefined) {
        tiles.push({
          ...this.tile('reports', listings.openReports, 'reports-open', {}),
          link: '/account/admin',
        });
      }
    }
    if (users) {
      const accounts = users.accounts;
      tiles.push(
        accounts.previousCreated === null
          ? this.tile('accounts', accounts.created, 'accounts-total', {
              count: this.number(accounts.total),
            })
          : this.compared('accounts', accounts.created, accounts.previousCreated),
      );
    }
    return tiles;
  });

  /** Visitors and listings posted per day, for 7 and 30 days. */
  protected readonly chart = computed<ChartDay[]>(() => {
    const stats = this.stats();
    const visitors = stats?.users?.visitors.perDay ?? [];
    const posted = stats?.listings?.postedPerDay ?? [];
    const days = visitors.length >= posted.length ? visitors : posted;
    if (days.length < 2) {
      return [];
    }
    const countOf = (list: DayCount[], day: string) =>
      list.find((entry) => entry.day === day)?.count ?? 0;
    const max = Math.max(
      1,
      ...visitors.map((entry) => entry.count),
      ...posted.map((entry) => entry.count),
    );
    const format = new Intl.DateTimeFormat(this.locale.intlLocale(), {
      weekday: days.length > 7 ? undefined : 'short',
      day: 'numeric',
      timeZone: 'UTC',
    });
    return days.map(({ day }) => {
      const visitorCount = countOf(visitors, day);
      const postedCount = countOf(posted, day);
      return {
        label: format.format(new Date(`${day}T12:00:00Z`)),
        visitors: (visitorCount / max) * 100,
        visitorsLabel: this.number(visitorCount),
        posted: (postedCount / max) * 100,
        postedLabel: this.number(postedCount),
      };
    });
  });

  /** Web on a phone, the app, web on a computer. */
  protected readonly platforms = computed<Bar[]>(() => {
    const visitors = this.stats()?.users?.visitors;
    if (!visitors) {
      return [];
    }
    const mobileWeb = Math.max(0, visitors.mobile - visitors.app);
    return this.bars(
      [
        ['account.dashboard.platforms.mobile-web', mobileWeb],
        ['account.dashboard.platforms.app', visitors.app],
        ['account.dashboard.platforms.desktop-web', visitors.desktop],
      ],
      true,
      visitors.total,
    );
  });

  protected readonly sources = computed<Bar[]>(() => {
    const visitors = this.stats()?.users?.visitors;
    if (!visitors) {
      return [];
    }
    return this.bars(
      visitors.sources.map(({ source, count }) => [`account.dashboard.sources.${source}`, count]),
      true,
      visitors.total,
    );
  });

  protected readonly categories = computed<Bar[]>(() => {
    const labels = this.categoryLabels();
    const list = this.stats()?.listings?.categories ?? [];
    return this.bars(
      list.map(({ code, count }) => [labels.get(code) ?? code, count]),
      false,
    );
  });

  protected readonly governorates = computed<Bar[]>(() => {
    const labels = this.governorateLabels();
    const list = this.stats()?.listings?.governorates ?? [];
    return this.bars(
      list.map(({ code, count }) => [labels.get(code) ?? code, count]),
      false,
    );
  });

  protected readonly activity = computed(() => {
    const { listings, messaging, social } = this.stats() ?? {};
    const posts = (network: 'facebook' | 'instagram') =>
      social
        ? {
            published: this.number(
              social.sellers[network].published + social.house[network].published,
            ),
            failed: social.sellers[network].failed + social.house[network].failed,
          }
        : null;
    return {
      views: listings ? this.number(listings.views) : null,
      renewed: listings ? this.number(listings.renewed) : null,
      houseShared: listings ? this.number(listings.houseShared) : null,
      conversations: messaging ? this.number(messaging.conversations) : null,
      messages: messaging ? this.number(messaging.messages) : null,
      reports: messaging?.totalReports ?? null,
      facebook: posts('facebook'),
      instagram: posts('instagram'),
    };
  });

  ngOnInit(): void {
    void this.load();
    void this.loadLabels();
    const window = this.document.defaultView;
    if (window) {
      const timer = window.setInterval(() => {
        if (this.document.visibilityState !== 'hidden') {
          void this.load();
        }
      }, DASHBOARD_REFRESH_MS);
      this.destroyRef.onDestroy(() => window.clearInterval(timer));
    }
  }

  protected choose(period: string | null): void {
    if (period && PERIODS.includes(period as StatsPeriod) && period !== this.period()) {
      this.period.set(period as StatsPeriod);
      this.state.set('loading');
      void this.load();
    }
  }

  protected async load(): Promise<void> {
    void this.pros
      .list({ approval: 'PENDING' })
      .then((items) => this.pendingPros.set(items.length))
      .catch(() => this.pendingPros.set(null));
    const load = ++this.loads;
    const stats = await this.api.load(this.period());
    // An answer for a period that is no longer the chosen one is dropped
    if (load === this.loads) {
      this.stats.set(stats);
      this.updatedAt.set(new Date());
      this.state.set('ready');
    }
  }

  private async loadLabels(): Promise<void> {
    const lang = this.locale.lang();
    try {
      const [families, governorates] = await Promise.all([
        this.referentials.categories(),
        this.referentials.governorates(),
      ]);
      this.categoryLabels.set(
        new Map(families.map((family) => [family.code, labelOf(family.label, lang)])),
      );
      this.governorateLabels.set(
        new Map(
          governorates.map((governorate) => [governorate.code, labelOf(governorate.label, lang)]),
        ),
      );
    } catch {
      // The codes show instead of the names.
    }
  }

  private tile(id: string, value: number, hint: string, params: Record<string, string>): Tile {
    return {
      id,
      label: `account.dashboard.tiles.${id}`,
      value: this.number(value),
      hint: `account.dashboard.tiles.${hint}`,
      hintParams: params,
      trend: null,
    };
  }

  /** A tile compared with the period of the same length just before (none for all time). */
  private compared(id: string, value: number, previous: number | null): Tile {
    const tile = this.tile(id, value, '', {});
    if (previous === null) {
      return { ...tile, hint: null };
    }
    const trend = value > previous ? 'up' : value < previous ? 'down' : null;
    if (previous === 0) {
      return { ...tile, hint: `account.dashboard.trend.${value === 0 ? 'same' : 'new'}`, trend };
    }
    const change = Math.round(((value - previous) / previous) * 100);
    return {
      ...tile,
      hint: 'account.dashboard.trend.change',
      hintParams: { change: `${change > 0 ? '+' : ''}${this.number(change)}` },
      trend,
    };
  }

  /**
   * Bars in % of the longest one, or of `total` for shares (the count then shows as a share).
   * `translate`: the labels are translation keys.
   */
  private bars(rows: [string, number][], translate: boolean, total?: number): Bar[] {
    const max = Math.max(1, ...rows.map(([, count]) => count));
    return rows.map(([label, count]) => ({
      labelKey: translate ? label : null,
      label,
      value:
        total === undefined
          ? this.number(count)
          : `${this.number(Math.round((count / Math.max(1, total)) * 100))}%`,
      percent: total === undefined ? (count / max) * 100 : (count / Math.max(1, total)) * 100,
    }));
  }

  private number(value: number): string {
    return formatNumber(value, this.locale.intlLocale());
  }
}
