import { HttpErrorResponse } from '@angular/common/http';
import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  inject,
  Injector,
  OnInit,
  signal,
  viewChild,
} from '@angular/core';
import {
  FormField,
  form,
  maxLength,
  minLength,
  required,
  validate,
  ReadonlyFieldTree,
} from '@angular/forms/signals';
import { RouterLink } from '@angular/router';
import { TranslocoPipe } from '@jsverse/transloco';
import { problemCode } from '@soukly/auth';
import { LocalePathPipe, LocaleService } from '@soukly/i18n';
import { UiAlert, UiButton, UiField, UiFieldControl } from '@soukly/ui';
import { PageMeta } from '../shared/page-meta';
import {
  CONTACT_MESSAGE_MAX,
  CONTACT_MESSAGE_MIN,
  CONTACT_NAME_MAX,
  CONTACT_TOPICS,
  ContactApi,
  ContactTopic,
} from './contact-api';

const EMAIL_FORMAT = /^[^\s@]+@[^\s@]+\.[^\s@]+$/u;

type SendError = 'throttled' | 'unavailable' | 'unexpected';

/**
 * Contact form, `/{lang}/contact`: name, email, topic and message, sent by email to the owners of
 * Soukly, who answer from their mailbox. A hidden field catches robots; the gateway and
 * user-service limit the messages. Nothing is stored: the page says so.
 */
@Component({
  selector: 'app-contact-page',
  imports: [
    FormField,
    RouterLink,
    TranslocoPipe,
    LocalePathPipe,
    UiAlert,
    UiButton,
    UiField,
    UiFieldControl,
  ],
  templateUrl: './contact-page.html',
  styleUrl: './contact-page.css',
  providers: [PageMeta],
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ContactPage implements OnInit {
  private readonly api = inject(ContactApi);
  private readonly locale = inject(LocaleService);
  private readonly meta = inject(PageMeta);
  private readonly injector = inject(Injector);
  private readonly sendAlert = viewChild(UiAlert);

  protected readonly topics = CONTACT_TOPICS;
  protected readonly messageMax = CONTACT_MESSAGE_MAX;
  protected readonly model = signal({
    name: '',
    email: '',
    topic: '' as ContactTopic | '',
    message: '',
    website: '',
  });
  protected readonly form = form(this.model, (path) => {
    required(path.name, { error: { kind: 'name.required' } });
    maxLength(path.name, CONTACT_NAME_MAX, { error: { kind: 'name.length' } });
    required(path.email, { error: { kind: 'email.required' } });
    validate(path.email, ({ value }) =>
      value().trim() && !EMAIL_FORMAT.test(value().trim()) ? { kind: 'email.format' } : null,
    );
    required(path.topic, { error: { kind: 'topic.required' } });
    required(path.message, { error: { kind: 'message.required' } });
    minLength(path.message, CONTACT_MESSAGE_MIN, { error: { kind: 'message.length' } });
    maxLength(path.message, CONTACT_MESSAGE_MAX, { error: { kind: 'message.length' } });
  });

  protected readonly sending = signal(false);
  protected readonly sent = signal<string | null>(null);
  protected readonly error = signal<SendError | null>(null);

  ngOnInit(): void {
    this.meta.set('contact-form.seo.title', 'contact-form.seo.description');
  }

  /** Translation key of the first error of a field, once it was left or the form submitted. */
  protected errorKey(field: ReadonlyFieldTree<unknown>): string | null {
    const state = field();
    const first = state.touched() ? state.errors()[0] : undefined;
    return first ? `catalog.contact-form.errors.${first.kind}` : null;
  }

  protected typeWebsite(event: Event): void {
    const website = (event.target as HTMLInputElement).value;
    this.model.update((value) => ({ ...value, website }));
  }

  protected async onSubmit(event: Event): Promise<void> {
    event.preventDefault();
    this.form().markAsTouched();
    if (this.form().invalid()) {
      [this.form.name, this.form.email, this.form.topic, this.form.message]
        .find((field) => field().invalid())?.()
        .focusBoundControl();
      return;
    }
    const value = this.model();
    this.sending.set(true);
    this.error.set(null);
    try {
      await this.api.send({
        name: value.name.trim(),
        email: value.email.trim(),
        topic: value.topic as ContactTopic,
        message: value.message.trim(),
        language: this.locale.lang(),
        website: value.website,
      });
      this.sent.set(value.email.trim());
    } catch (error) {
      this.error.set(sendError(error));
      afterNextRender(() => this.sendAlert()?.focus(), { injector: this.injector });
    } finally {
      this.sending.set(false);
    }
  }

  protected another(): void {
    this.model.update((value) => ({ ...value, topic: '', message: '' }));
    this.form.topic().reset();
    this.form.message().reset();
    this.sent.set(null);
  }
}

function sendError(error: unknown): SendError {
  if (error instanceof HttpErrorResponse && error.status === 429) {
    return 'throttled';
  }
  return problemCode(error) === 'contact-unavailable' ? 'unavailable' : 'unexpected';
}
