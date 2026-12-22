import { i18nTesting, Lang } from '@soukly/i18n';
import ar from '../i18n/ar.json';
import en from '../i18n/en.json';
import fr from '../i18n/fr.json';

/**
 * Transloco for unit tests, with the real root translations (libs/layout/i18n), served as
 * `i18n/<lang>.json` by the shell and the mobile app.
 */
export function rootI18nTesting(lang: Lang = 'fr') {
  return i18nTesting({ fr, ar, en }, lang);
}
