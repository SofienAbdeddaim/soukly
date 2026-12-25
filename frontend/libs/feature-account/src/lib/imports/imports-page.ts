import { DOCUMENT } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { LucideDownload, LucideUpload } from '@lucide/angular';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { UiAlert, UiButton, UiSkeleton } from '@soukly/ui';
import { PageHeader } from '../shared/page-header';
import { ImportApi, ImportSummary } from './import-api';
import { refusal, saveBlob } from './import-errors';

/**
 * "Import my stock" (`/{lang}/account/imports`, PRO-02): the templates, the upload of the
 * spreadsheet and its photos (on a computer only: the form is hidden on a phone, which keeps the
 * history and the publication), and "My imports". The rows are checked by listing-service; the
 * review page opens once the file is read.
 */
@Component({
  selector: 'app-imports-page',
  imports: [
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    LucideDownload,
    LucideUpload,
    UiAlert,
    UiButton,
    UiSkeleton,
    PageHeader,
  ],
  templateUrl: './imports-page.html',
  styleUrl: './imports.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ImportsPage implements OnInit {
  private readonly api = inject(ImportApi);
  private readonly locale = inject(LocaleService);
  private readonly router = inject(Router);
  private readonly document = inject(DOCUMENT);

  protected readonly state = signal<'loading' | 'ready' | 'error' | 'not-pro'>('loading');
  protected readonly imports = signal<ImportSummary[]>([]);
  protected readonly file = signal<File | null>(null);
  protected readonly photos = signal<File[]>([]);
  protected readonly sending = signal(false);
  protected readonly error = signal<{ key: string; value: string | null } | null>(null);

  protected readonly items = computed(() => {
    const date = new Intl.DateTimeFormat(`${this.locale.intlLocale()}-u-nu-latn`, {
      dateStyle: 'medium',
    });
    return this.imports().map((item) => ({ ...item, date: date.format(new Date(item.createdAt)) }));
  });

  ngOnInit(): void {
    void this.load();
  }

  protected async load(): Promise<void> {
    try {
      this.imports.set(await this.api.list());
      this.state.set('ready');
    } catch {
      this.state.set('error');
    }
  }

  protected chooseFile(event: Event): void {
    this.file.set((event.target as HTMLInputElement).files?.[0] ?? null);
    this.error.set(null);
  }

  protected choosePhotos(event: Event): void {
    this.photos.set(Array.from((event.target as HTMLInputElement).files ?? []));
    this.error.set(null);
  }

  protected async download(format: 'xlsx' | 'csv'): Promise<void> {
    const lang = this.locale.lang();
    try {
      const blob = await this.api.template(format, lang, format === 'csv' ? 'vehicles' : undefined);
      saveBlob(this.document, blob, `soukly-import-${lang}.${format}`);
    } catch {
      this.error.set({ key: 'account.imports.errors.template', value: null });
    }
  }

  protected async send(event: Event): Promise<void> {
    event.preventDefault();
    const file = this.file();
    if (!file) {
      this.error.set({ key: 'account.imports.codes.file.required', value: null });
      return;
    }
    this.sending.set(true);
    this.error.set(null);
    try {
      const created = await this.api.start(file, this.photos());
      await this.router.navigateByUrl(
        `/${this.locale.lang()}/account/imports/${created.summary.id}`,
      );
    } catch (error) {
      const refused = refusal(error);
      if (refused) {
        this.error.set({ key: `account.imports.codes.${refused.code}`, value: refused.value });
      } else if (error instanceof HttpErrorResponse && error.status === 403) {
        this.state.set('not-pro');
      } else if (error instanceof HttpErrorResponse && error.status === 413) {
        this.error.set({ key: 'account.imports.codes.photos.too-large', value: null });
      } else {
        this.error.set({ key: 'account.imports.errors.send', value: null });
      }
    } finally {
      this.sending.set(false);
    }
  }
}
