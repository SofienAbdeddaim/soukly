import {
  currencySymbol,
  formatDayMonth,
  formatLocalDate,
  formatNumber,
  formatPrice,
  formatRelativeDay,
  formatRelativeTime,
  formatTime,
  formatWeekday,
} from './format';

/** Intl puts direction marks (U+200E, U+200F) and non-breaking spaces in its output. */
function plain(text: string): string {
  return text.replace(/[\u200e\u200f]/g, '').replace(/[\u00a0\u202f]/g, ' ');
}

describe('formats', () => {
  describe('price, in whole dinars', () => {
    it('is localized in the three languages, without decimals', () => {
      expect(plain(formatPrice(1250, 'fr-TN'))).toBe('1 250 DT');
      expect(plain(formatPrice(1250, 'ar-TN'))).toBe('1.250 د.ت.');
      expect(plain(formatPrice(1250, 'en-TN'))).toBe('TND 1,250');
    });

    it('separates the French thousands with a space that every font draws', () => {
      expect(formatPrice(1000, 'fr-TN')).toBe('1\u00a0000\u00a0DT');
      expect(formatNumber(32000, 'fr-TN')).toBe('32\u00a0000');
    });

    it('never shows millimes', () => {
      expect(plain(formatPrice(180, 'fr-TN'))).toBe('180 DT');
      expect(plain(formatPrice(0, 'en-TN'))).toBe('TND 0');
    });
  });

  it('gives the symbol of the dinar for a price field', () => {
    expect(currencySymbol('fr-TN')).toBe('DT');
    expect(currencySymbol('ar-TN')).toBe('د.ت.');
    expect(currencySymbol('en-TN')).toBe('TND');
  });

  it('groups the thousands of a number in the language', () => {
    expect(plain(formatNumber(32000, 'fr-TN'))).toBe('32 000');
    expect(plain(formatNumber(32000, 'ar-TN'))).toBe('32.000');
    expect(plain(formatNumber(32000, 'en-TN'))).toBe('32,000');
  });

  it('writes digits in Latin script in Arabic too', () => {
    expect(formatPrice(1250, 'ar-TN')).toMatch(/1.250/);
    expect(formatLocalDate('2026-10-12T10:00:00Z', 'ar-TN')).not.toMatch(/[٠-٩]/);
    expect(formatRelativeTime(Date.now() - 3 * 3600_000, 'ar-TN')).toMatch(/3/);
  });

  it('formats a date with dateStyle medium', () => {
    const date = new Date(2026, 9, 12, 10, 0);
    expect(plain(formatLocalDate(date, 'fr-TN'))).toBe('12 oct. 2026');
    expect(plain(formatLocalDate(date, 'ar-TN'))).toBe('12/10/2026');
    expect(plain(formatLocalDate(date, 'en-TN'))).toBe('Oct 12, 2026');
  });

  describe('relative time', () => {
    const now = new Date(2026, 9, 15, 12, 0).getTime();
    const hoursAgo = (hours: number) => now - hours * 3600_000;

    it('says "yesterday" in the three languages', () => {
      expect(formatRelativeTime(hoursAgo(24), 'fr-TN', now)).toBe('hier');
      expect(formatRelativeTime(hoursAgo(24), 'ar-TN', now)).toBe('أمس');
      expect(formatRelativeTime(hoursAgo(24), 'en-TN', now)).toBe('yesterday');
    });

    it('uses the largest fitting unit', () => {
      expect(plain(formatRelativeTime(hoursAgo(2), 'fr-TN', now))).toBe('il y a 2 heures');
      expect(plain(formatRelativeTime(now - 30_000, 'en-TN', now))).toBe('30 seconds ago');
      expect(plain(formatRelativeTime(hoursAgo(72), 'en-TN', now))).toBe('3 days ago');
      expect(plain(formatRelativeTime(hoursAgo(24 * 14), 'en-TN', now))).toBe('2 weeks ago');
      expect(plain(formatRelativeTime(now, 'en-TN', now))).toBe('now');
    });
  });

  describe('dates of the messages (CHAT-04)', () => {
    const date = new Date(2026, 11, 12, 17, 42);

    it('gives the time with Latin digits', () => {
      expect(formatTime(date, 'fr-TN')).toBe('17:42');
      expect(plain(formatTime(date, 'ar-TN'))).toBe('17:42');
      expect(formatTime(new Date(2026, 11, 12, 9, 5), 'en-TN')).toBe('09:05');
    });

    it('gives the day and month without the year', () => {
      expect(plain(formatDayMonth(date, 'fr-TN'))).toBe('12 déc.');
      expect(formatDayMonth(date, 'en-TN')).not.toMatch(/2026/);
    });

    it('gives the day of the week and today or yesterday as words', () => {
      expect(formatWeekday(date, 'fr-TN')).toBe('sam.');
      expect(formatRelativeDay(0, 'fr-TN')).toBe('aujourd’hui');
      expect(formatRelativeDay(-1, 'ar-TN')).toBe('أمس');
    });
  });
});
