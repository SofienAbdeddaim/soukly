import { MessageView } from '@soukly/messaging-data';
import { byDay, dayLabel, daysAgo, inboxTime } from './message-dates';

const NOW = new Date(2026, 11, 23, 18, 0);
const at = (day: number, hour = 10, minute = 0) => new Date(2026, 11, day, hour, minute);

describe('dates of the messages', () => {
  it('counts local days, not periods of 24 hours', () => {
    expect(daysAgo(at(23, 0, 5), NOW)).toBe(0);
    expect(daysAgo(at(22, 23, 59), NOW)).toBe(1);
    expect(daysAgo(at(16), NOW)).toBe(7);
  });

  it('gives the time of an inbox row like the mockups', () => {
    expect(inboxTime(at(23, 17, 42), 'fr-TN', NOW)).toBe('17:42');
    expect(inboxTime(at(22), 'fr-TN', NOW)).toBe('Hier');
    expect(inboxTime(at(21), 'fr-TN', NOW)).toBe('Lun.');
    expect(inboxTime(at(12), 'fr-TN', NOW).replace(/\u00a0/g, ' ')).toBe('12 déc.');
    expect(inboxTime(at(22), 'ar-TN', NOW)).toBe('أمس');
  });

  it('labels the day separators', () => {
    expect(dayLabel(at(23), 'fr-TN', NOW)).toBe('Aujourd’hui');
    expect(dayLabel(at(22), 'en-TN', NOW)).toBe('Yesterday');
    expect(dayLabel(at(20), 'fr-TN', NOW).replace(/\u00a0/g, ' ')).toBe('20 déc.');
  });

  it('groups the messages by day, oldest first', () => {
    const message = (id: string, sentAt: Date): MessageView => ({
      id,
      body: id,
      sentByMe: false,
      sentAt: sentAt.toISOString(),
      read: true,
    });
    const days = byDay(
      [message('a', at(22, 9)), message('b', at(22, 20)), message('c', at(23, 8))],
      'fr-TN',
      NOW,
    );
    expect(days.map((day) => day.label)).toEqual(['Hier', 'Aujourd’hui']);
    expect(days.map((day) => day.messages.map((item) => item.id))).toEqual([['a', 'b'], ['c']]);
  });
});
