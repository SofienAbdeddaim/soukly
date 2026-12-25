import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  Injector,
  input,
  OnInit,
  output,
  signal,
  untracked,
  viewChild,
} from '@angular/core';
import {
  FormField,
  form,
  readonly,
  ReadonlyFieldTree,
  required,
  submit,
  validate,
} from '@angular/forms/signals';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemFieldErrors } from '@soukly/auth';
import { LocaleService } from '@soukly/i18n';
import {
  BUSINESS_TYPES,
  BusinessType,
  Delegation,
  Governorate,
  labelOf,
  ProApi,
  ReferentialsApi,
} from '@soukly/listing-data';
import { UiAlert, UiButton, UiField, UiFieldControl } from '@soukly/ui';
import { apiFieldErrors, generalErrorKey } from '../shared/api-errors';
import { codeError, codePointLength, errorKey, focusFirstInvalid } from '../shared/validation';
import { OwnPro, ProAccountApi, proInvites } from './pro-account-api';

interface ProModel {
  businessName: string;
  businessType: BusinessType | '';
  governorateCode: string;
  delegationCode: string;
  registrationNumber: string;
  openingHours: string;
  description: string;
  websiteUrl: string;
  facebookUrl: string;
  slug: string;
}

const EMPTY: ProModel = {
  businessName: '',
  businessType: '',
  governorateCode: '',
  delegationCode: '',
  registrationNumber: '',
  openingHours: '',
  description: '',
  websiteUrl: '',
  facebookUrl: '',
  slug: '',
};

const SLUG = /^[a-z0-9]+(-[a-z0-9]+)*$/;

/**
 * "I am a professional" (PRO-01): business name, type, place, private registration number, hours,
 * description, links and logo; the address of the shop page once the profile exists. Same rules
 * as the API, whose field codes are shown under the fields.
 */
@Component({
  selector: 'app-pro-form',
  imports: [FormField, TranslocoPipe, UiAlert, UiButton, UiField, UiFieldControl],
  templateUrl: './pro-form.html',
  styleUrl: './pro-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ProForm implements OnInit {
  private readonly api = inject(ProAccountApi);
  private readonly logos = inject(ProApi);
  private readonly referentials = inject(ReferentialsApi);
  private readonly locale = inject(LocaleService);
  private readonly injector = inject(Injector);
  private readonly generalAlert = viewChild(UiAlert);

  /** Null for a private account that becomes a pro. */
  readonly pro = input<OwnPro | null>(null);
  readonly saved = output<OwnPro>();

  protected readonly types = BUSINESS_TYPES;
  protected readonly model = signal<ProModel>(EMPTY);
  protected readonly logo = signal<{ key: string | null; url: string | null }>({
    key: null,
    url: null,
  });
  protected readonly logoUploading = signal(false);
  protected readonly logoError = signal(false);
  protected readonly governorates = signal<Governorate[]>([]);
  protected readonly delegations = signal<Delegation[]>([]);
  protected readonly submitting = signal(false);
  protected readonly generalError = signal<string | null>(null);
  protected readonly errorKey = errorKey;

  protected readonly form = form(this.model, (path) => {
    required(path.businessName, { error: codeError('businessName.required') });
    validate(path.businessName, ({ value }) => {
      const length = codePointLength(value().trim());
      return value().trim() && (length < 2 || length > 60)
        ? codeError('businessName.length')
        : null;
    });
    required(path.businessType, { error: codeError('businessType.required') });
    required(path.governorateCode, { error: codeError('governorateCode.required') });
    required(path.delegationCode, { error: codeError('delegationCode.required') });
    validate(path.registrationNumber, ({ value }) => {
      const text = value().trim();
      return text &&
        (text.length < 3 || text.length > 40 || !/^[A-Za-z0-9][A-Za-z0-9 ./-]*$/.test(text))
        ? codeError('registrationNumber.invalid')
        : null;
    });
    validate(path.openingHours, ({ value }) =>
      codePointLength(value().trim()) > 100 ? codeError('openingHours.length') : null,
    );
    validate(path.description, ({ value }) =>
      codePointLength(value().trim()) > 500 ? codeError('description.length') : null,
    );
    validate(path.websiteUrl, ({ value }) =>
      value().trim() && !looksLikeUrl(value()) ? codeError('websiteUrl.invalid') : null,
    );
    validate(path.facebookUrl, ({ value }) =>
      value().trim() && !looksLikeFacebook(value()) ? codeError('facebookUrl.invalid') : null,
    );
    readonly(path.slug, () => this.slugLocked());
    validate(path.slug, ({ value }) =>
      value().trim() && !SLUG.test(value().trim()) ? codeError('slug.invalid') : null,
    );
  });

  protected readonly governorateOptions = computed(() => {
    const lang = this.locale.lang();
    return this.governorates().map((item) => ({
      code: item.code,
      label: labelOf(item.label, lang),
    }));
  });
  protected readonly delegationOptions = computed(() => {
    const lang = this.locale.lang();
    return this.delegations().map((item) => ({
      code: item.code,
      label: labelOf(item.label, lang),
    }));
  });
  protected readonly descriptionLength = computed(() => codePointLength(this.model().description));
  /** The address may change once every 30 days. */
  protected readonly slugLocked = computed(() => {
    const from = this.pro()?.slugChangeAllowedFrom;
    return from ? new Date(from).getTime() > Date.now() : false;
  });
  protected readonly slugAllowedFrom = computed(() => {
    const from = this.pro()?.slugChangeAllowedFrom;
    return from
      ? new Intl.DateTimeFormat(`${this.locale.intlLocale()}-u-nu-latn`, {
          dateStyle: 'long',
        }).format(new Date(from))
      : '';
  });

  private readonly fieldsInOrder: ReadonlyFieldTree<unknown>[] = [
    this.form.businessName,
    this.form.businessType,
    this.form.governorateCode,
    this.form.delegationCode,
    this.form.registrationNumber,
    this.form.openingHours,
    this.form.description,
    this.form.websiteUrl,
    this.form.facebookUrl,
    this.form.slug,
  ];

  constructor() {
    // The delegations follow the governorate; a delegation of another governorate is cleared.
    effect(() => {
      const governorate = this.model().governorateCode;
      untracked(() => void this.loadDelegations(governorate));
    });
  }

  ngOnInit(): void {
    void this.referentials.governorates().then((items) => this.governorates.set(items));
    const pro = this.pro();
    if (pro) {
      this.fill(pro);
    }
  }

  protected async onLogo(event: Event): Promise<void> {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.logoError.set(false);
    this.logoUploading.set(true);
    try {
      const uploaded = await this.logos.uploadLogo(file, file.name);
      this.logo.set({ key: uploaded.key, url: uploaded.url });
    } catch {
      this.logoError.set(true);
    } finally {
      this.logoUploading.set(false);
    }
  }

  protected removeLogo(): void {
    this.logo.set({ key: null, url: null });
  }

  protected async onSubmit(event: Event): Promise<void> {
    event.preventDefault();
    this.generalError.set(null);
    this.form().markAsTouched();
    if (this.form().invalid()) {
      focusFirstInvalid(this.fieldsInOrder);
      return;
    }
    this.submitting.set(true);
    let updated = null as OwnPro | null;
    await submit(this.form, {
      action: async () => {
        const value = this.model();
        const current = this.pro();
        const slug = value.slug.trim();
        try {
          updated = await this.api.save({
            businessName: value.businessName.trim(),
            businessType: value.businessType as BusinessType,
            governorateCode: value.governorateCode,
            delegationCode: value.delegationCode,
            logoKey: this.logo().key,
            description: optional(value.description),
            openingHours: optional(value.openingHours),
            websiteUrl: optional(value.websiteUrl),
            facebookUrl: optional(value.facebookUrl),
            registrationNumber: optional(value.registrationNumber),
            slug: current && slug && slug !== current.slug ? slug : null,
            inviteCode: current ? null : proInvites.read(),
          });
          return undefined;
        } catch (error) {
          const fieldErrors = apiFieldErrors(error, {
            businessName: this.form.businessName,
            businessType: this.form.businessType,
            governorateCode: this.form.governorateCode,
            delegationCode: this.form.delegationCode,
            registrationNumber: this.form.registrationNumber,
            openingHours: this.form.openingHours,
            description: this.form.description,
            websiteUrl: this.form.websiteUrl,
            facebookUrl: this.form.facebookUrl,
            slug: this.form.slug,
          });
          if (fieldErrors.length === 0) {
            const invite = problemFieldErrors(error).some(
              (item) => item.code === 'inviteCode.invalid',
            );
            if (invite) {
              // A used or expired invite: the profile is saved without it on the next try.
              proInvites.clear();
            }
            this.generalError.set(invite ? 'account.pro.invite-invalid' : generalErrorKey(error));
          }
          return fieldErrors;
        }
      },
    });
    this.submitting.set(false);
    if (updated) {
      proInvites.clear();
      this.fill(updated);
      this.saved.emit(updated);
      return;
    }
    afterNextRender(
      () => {
        if (this.form().invalid()) {
          focusFirstInvalid(this.fieldsInOrder);
        } else if (this.generalError()) {
          this.generalAlert()?.focus();
        }
      },
      { injector: this.injector },
    );
  }

  private fill(pro: OwnPro): void {
    this.model.set({
      businessName: pro.businessName,
      businessType: pro.businessType,
      governorateCode: pro.governorateCode,
      delegationCode: pro.delegationCode,
      registrationNumber: pro.registrationNumber ?? '',
      openingHours: pro.openingHours ?? '',
      description: pro.description ?? '',
      websiteUrl: pro.websiteUrl ?? '',
      facebookUrl: pro.facebookUrl ?? '',
      slug: pro.slug,
    });
    this.logo.set({ key: pro.logoKey, url: pro.logoUrl });
  }

  private async loadDelegations(governorate: string): Promise<void> {
    if (!governorate) {
      this.delegations.set([]);
      return;
    }
    const items = await this.referentials.delegations(governorate).catch(() => []);
    if (this.model().governorateCode !== governorate) {
      return;
    }
    this.delegations.set(items);
    const delegation = this.model().delegationCode;
    if (delegation && !items.some((item) => item.code === delegation)) {
      this.model.update((model) => ({ ...model, delegationCode: '' }));
    }
  }
}

function optional(value: string): string | null {
  const text = value.trim();
  return text === '' ? null : text;
}

/** `auto-sfax.tn` or `https://auto-sfax.tn/…`: the API adds `https://`. */
function looksLikeUrl(value: string): boolean {
  const text = value.trim();
  if (text.length > 300) {
    return false;
  }
  try {
    const url = new URL(/^https?:\/\//i.test(text) ? text : `https://${text}`);
    return url.hostname.includes('.');
  } catch {
    return false;
  }
}

function looksLikeFacebook(value: string): boolean {
  if (!looksLikeUrl(value)) {
    return false;
  }
  const text = value.trim();
  const host = new URL(/^https?:\/\//i.test(text) ? text : `https://${text}`).hostname;
  return /^((www|m|web|business)\.)?facebook\.com$/i.test(host);
}
