import {
  formatDayMonth,
  formatRelativeDay,
  formatTime,
  formatWeekday,
  type DateInput,
} from '@soukly/i18n';
import { MessageView } from '@soukly/messaging-data';

const DAY_MS = 24 * 3600_000;

/** Whole days between the local day of `value` and the local day of `now` (0 today, 1 yesterday). */
export function daysAgo(value: DateInput, now: Date = new Date()): number {
  const day = (date: Date) => new Date(date.getFullYear(), date.getMonth(), date.getDate());
  return Math.round((day(now).getTime() - day(new Date(value)).getTime()) / DAY_MS);
}

/** Upper-cases the first letter: Intl gives "aujourd’hui", a separator shows "Aujourd’hui". */
function capitalize(text: string): string {
  return text.charAt(0).toLocaleUpperCase() + text.slice(1);
}

/**
 * Time of the last activity in a row of the inbox, as on the mockups: "17:42" today, "Hier",
 * "Lun." within the week, then "12 déc.".
 */
export function inboxTime(value: DateInput, locale: string, now: Date = new Date()): string {
  const days = daysAgo(value, now);
  if (days <= 0) {
    return formatTime(value, locale);
  }
  if (days === 1) {
    return capitalize(formatRelativeDay(-1, locale));
  }
  if (days < 7) {
    return capitalize(formatWeekday(value, locale));
  }
  return formatDayMonth(value, locale);
}

/** Label of a day separator in a conversation: "Aujourd’hui", "Hier", "12 déc.". */
export function dayLabel(value: DateInput, locale: string, now: Date = new Date()): string {
  const days = daysAgo(value, now);
  if (days <= 1) {
    return capitalize(formatRelativeDay(-Math.max(days, 0), locale));
  }
  return formatDayMonth(value, locale);
}

/** Messages of one day, oldest first, under its separator. */
export interface MessageDay {
  key: string;
  label: string;
  messages: MessageView[];
}

/** Groups the messages (oldest first) by local day. */
export function byDay(
  messages: readonly MessageView[],
  locale: string,
  now: Date = new Date(),
): MessageDay[] {
  const days: MessageDay[] = [];
  for (const message of messages) {
    const date = new Date(message.sentAt);
    const key = `${date.getFullYear()}-${date.getMonth()}-${date.getDate()}`;
    const last = days.at(-1);
    if (last?.key === key) {
      last.messages.push(message);
    } else {
      days.push({ key, label: dayLabel(date, locale, now), messages: [message] });
    }
  }
  return days;
}
