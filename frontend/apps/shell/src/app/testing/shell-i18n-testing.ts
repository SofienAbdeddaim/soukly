import { Lang } from '@soukly/i18n';
import { rootI18nTesting } from '@soukly/layout/testing';

/** Transloco for the shell unit tests, with the real root translations. */
export function shellI18nTesting(lang: Lang = 'fr') {
  return rootI18nTesting(lang);
}
