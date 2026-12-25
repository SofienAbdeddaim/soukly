import {
  ChangeDetectionStrategy,
  Component,
  computed,
  DestroyRef,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { asapScheduler, filter, map, merge, observeOn } from 'rxjs';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { Governorate, labelOf, ReferentialsApi, ShareNetwork } from '@soukly/listing-data';
import { SocialApi, SocialConnection } from '@soukly/social-data';
import {
  UiAlert,
  UiBadge,
  UiBadgeTone,
  UiButton,
  UiCheckbox,
  UiCheckboxControl,
  UiSkeleton,
} from '@soukly/ui';
import { PageHeader } from '../shared/page-header';
import {
  ImportApi,
  ImportColumn,
  ImportDetail,
  ImportRow,
  Published,
  RowError,
} from './import-api';

/** How often the page reads the import again while its drafts are being made. */
export const IMPORT_POLL_MS = 2000;

const NETWORKS: ShareNetwork[] = ['FACEBOOK', 'INSTAGRAM'];

interface ShareOption {
  network: ShareNetwork;
  name: string;
}

/** The row being fixed: its new cells. */
interface Editing {
  key: string;
  cells: Record<string, string>;
}

/**
 * Review of an import (`/{lang}/account/imports/{id}`, PRO-02): every row with its state and, for
 * a row in error, the cell and the message in the language of the page. A row in error can be
 * fixed in place (checked again by listing-service, its draft made at once) or skipped. "Publish N
 * listings" publishes the drafts of the import with one share choice (SOC-03); the posts are then
 * spaced by social-publisher. The page reads the import again while its drafts are being made.
 */
@Component({
  selector: 'app-import-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    UiAlert,
    UiBadge,
    UiButton,
    UiCheckbox,
    UiCheckboxControl,
    UiSkeleton,
    PageHeader,
  ],
  templateUrl: './import-page.html',
  styleUrl: './imports.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ImportPage implements OnInit {
  private readonly api = inject(ImportApi);
  private readonly social = inject(SocialApi);
  private readonly referentials = inject(ReferentialsApi);
  private readonly locale = inject(LocaleService);
  private readonly transloco = inject(TranslocoService);

  /** Id of the import, from the route. */
  private readonly id = signal(inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '');

  protected readonly state = signal<'loading' | 'ready' | 'error' | 'not-found'>('loading');
  protected readonly detail = signal<ImportDetail | null>(null);
  protected readonly governorates = signal<Governorate[]>([]);
  protected readonly shareOptions = signal<ShareOption[]>([]);
  protected readonly shareTo = signal<ShareNetwork[]>([]);
  protected readonly houseShare = signal(true);
  protected readonly editing = signal<Editing | null>(null);
  protected readonly busy = signal<string | null>(null);
  protected readonly actionError = signal<string | null>(null);
  protected readonly publishing = signal(false);
  protected readonly published = signal<Published | null>(null);
  private timer: ReturnType<typeof setTimeout> | null = null;
  /** Messages of the row codes in the language of the page, once the "account" texts are loaded. */
  private readonly texts = toSignal(
    merge(
      this.transloco.langChanges$,
      this.transloco.events$.pipe(filter((event) => event.type === 'translationLoadSuccess')),
      // A scope loaded while a template renders: read the texts after that render
    ).pipe(
      observeOn(asapScheduler),
      map(() => Symbol()),
    ),
  );
  private readonly codes = computed(() => {
    this.texts();
    const codes: unknown = this.transloco.translateObject('account.imports.codes');
    return codes && typeof codes === 'object' ? (codes as Record<string, unknown>) : {};
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.stopPolling());
  }

  protected readonly summary = computed(() => this.detail()?.summary ?? null);
  protected readonly processing = computed(() => this.summary()?.status === 'PROCESSING');
  protected readonly duplicates = computed(
    () => this.detail()?.rows.filter((row) => row.warnings.length > 0).length ?? 0,
  );
  protected readonly ready = computed(
    () =>
      this.detail()?.rows.filter((row) => row.status === 'CREATED' || row.status === 'UPDATED')
        .length ?? 0,
  );

  protected readonly rows = computed(() => {
    const detail = this.detail();
    if (!detail) {
      return [];
    }
    const lang = this.locale.lang();
    const places = new Map(this.governorates().map((item) => [item.code, item]));
    const number = new Intl.NumberFormat(`${this.locale.intlLocale()}-u-nu-latn`);
    return detail.rows.map((row) => {
      const columns = detail.sheets.find((sheet) => sheet.name === row.sheet)?.columns ?? [];
      const price = row.cells['price'];
      const governorate = row.cells['governorate'];
      const known = governorate
        ? [...places.values()].find(
            (item) =>
              item.code === governorate.toLowerCase() ||
              [item.label.fr, item.label.ar, item.label.en].includes(governorate),
          )
        : undefined;
      const problem = row.errors[0] ?? row.warnings[0] ?? null;
      return {
        row,
        key: rowKey(row),
        title: row.cells['title'] ?? '',
        price: price && /^\d+$/.test(price) ? number.format(Number(price)) : (price ?? ''),
        governorate: known ? labelOf(known.label, lang) : (governorate ?? ''),
        photos: row.cells['photos']?.split(/[;,\n]/).filter((name) => name.trim()).length ?? 0,
        tone: tone(row),
        statusKey: row.warnings.length > 0 && row.status !== 'ERROR' ? 'DUPLICATE' : row.status,
        message: problem ? this.message(problem, columns) : '',
        columns,
      };
    });
  });

  ngOnInit(): void {
    void this.referentials.governorates().then(
      (items) => this.governorates.set(items),
      () => undefined,
    );
    void this.social.connections().then(
      (connections) => this.setShareOptions(connections),
      () => undefined,
    );
    void this.load();
  }

  protected async load(): Promise<void> {
    this.stopPolling();
    try {
      const detail = await this.api.get(this.id());
      this.detail.set(detail);
      this.state.set('ready');
      if (detail.summary.status === 'PROCESSING') {
        this.timer = setTimeout(() => void this.load(), IMPORT_POLL_MS);
      }
    } catch (error) {
      this.state.set(
        (error as { status?: number }).status === 404 && !this.detail() ? 'not-found' : 'error',
      );
    }
  }

  protected edit(row: ImportRow): void {
    this.actionError.set(null);
    this.editing.set({ key: rowKey(row), cells: { ...row.cells } });
  }

  protected type(code: string, event: Event): void {
    const value = (event.target as HTMLInputElement | HTMLTextAreaElement).value;
    this.editing.update((current) =>
      current ? { ...current, cells: { ...current.cells, [code]: value } } : current,
    );
  }

  protected cancel(): void {
    this.editing.set(null);
  }

  protected async save(row: ImportRow, event: Event): Promise<void> {
    event.preventDefault();
    const editing = this.editing();
    if (!editing) {
      return;
    }
    await this.act(row, () => this.api.fix(this.id(), row, editing.cells), true);
  }

  protected async skip(row: ImportRow, skip: boolean): Promise<void> {
    await this.act(row, () => this.api.skip(this.id(), row, skip), false);
  }

  protected toggleNetwork(network: ShareNetwork, event: Event): void {
    const checked = (event.target as HTMLInputElement).checked;
    this.shareTo.update((current) =>
      checked
        ? [...current.filter((item) => item !== network), network]
        : current.filter((item) => item !== network),
    );
  }

  protected toggleHouse(event: Event): void {
    this.houseShare.set((event.target as HTMLInputElement).checked);
  }

  protected async publish(): Promise<void> {
    this.publishing.set(true);
    this.actionError.set(null);
    try {
      this.published.set(await this.api.publish(this.id(), this.shareTo(), this.houseShare()));
      await this.load();
    } catch {
      this.actionError.set('account.imports.errors.publish');
    } finally {
      this.publishing.set(false);
    }
  }

  protected label(column: ImportColumn): string {
    return labelOf(column.label, this.locale.lang());
  }

  private async act(
    row: ImportRow,
    action: () => Promise<ImportDetail>,
    closeForm: boolean,
  ): Promise<void> {
    this.busy.set(rowKey(row));
    this.actionError.set(null);
    try {
      this.detail.set(await action());
      if (closeForm) {
        this.editing.set(null);
      }
    } catch {
      this.actionError.set('account.imports.errors.row');
    } finally {
      this.busy.set(null);
    }
  }

  private setShareOptions(connections: SocialConnection[]): void {
    const options = NETWORKS.flatMap((network) => {
      const connection = connections.find(
        (item) => item.network === network && item.status === 'CONNECTED',
      );
      return connection
        ? [{ network, name: connection.displayName, auto: connection.autoShare }]
        : [];
    });
    this.shareOptions.set(options.map(({ network, name }) => ({ network, name })));
    this.shareTo.set(options.filter((option) => option.auto).map((option) => option.network));
  }

  /** "Price: whole dinars only (1500.500)" in the language of the page. */
  private message(problem: RowError, columns: ImportColumn[]): string {
    const codes = (this.codes() ?? {}) as Record<string, unknown>;
    const found = problem.code
      .split('.')
      .reduce<unknown>(
        (node, part) =>
          node && typeof node === 'object' ? (node as Record<string, unknown>)[part] : undefined,
        codes,
      );
    const template = typeof found === 'string' ? found : String(codes['unknown'] ?? '{{code}}');
    const text = template
      .replaceAll('{{value}}', problem.value ?? '')
      .replaceAll('{{code}}', problem.code);
    const column = columns.find((item) => item.code === problem.column);
    const separator = this.locale.lang() === 'fr' ? ' : ' : ': ';
    return column ? `${this.label(column)}${separator}${text}` : text;
  }

  private stopPolling(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }
}

export function rowKey(row: ImportRow): string {
  return `${row.sheet}/${row.rowNumber}`;
}

function tone(row: ImportRow): UiBadgeTone {
  if (row.status === 'ERROR') {
    return 'danger';
  }
  if (row.warnings.length > 0 && row.status !== 'SKIPPED') {
    return 'warning';
  }
  switch (row.status) {
    case 'CREATED':
    case 'PUBLISHED':
      return 'success';
    case 'UPDATED':
    case 'VALID':
      return 'pending';
    default:
      return 'neutral';
  }
}
