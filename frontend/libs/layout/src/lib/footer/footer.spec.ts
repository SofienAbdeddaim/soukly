import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RUNTIME_CONFIG_URL } from '@soukly/listing-data';
import { rootI18nTesting } from '../../../testing';
import { appVersion, Footer } from './footer';

describe('Footer', () => {
  it('links to the contact form and the five legal pages, under the language prefix', async () => {
    TestBed.configureTestingModule({
      imports: [Footer, rootI18nTesting()],
      providers: [provideRouter([])],
    });
    const fixture = TestBed.createComponent(Footer);
    await fixture.whenStable();
    const links = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('nav a')).map(
      (link) => [link.textContent?.trim(), link.getAttribute('href')],
    );

    expect(links).toEqual([
      ['Contact', '/fr/contact'],
      ['Conditions', '/fr/legal/terms'],
      ['Confidentialité', '/fr/legal/privacy'],
      ['Règles de publication', '/fr/legal/posting-rules'],
      ['Mentions légales', '/fr/legal/notice'],
      ['Supprimer mes données', '/fr/legal/data-deletion'],
    ]);
  });

  it('shows the version deployed, a commit on 7 characters', async () => {
    TestBed.configureTestingModule({
      imports: [Footer, rootI18nTesting()],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(Footer);
    TestBed.inject(HttpTestingController)
      .expectOne(RUNTIME_CONFIG_URL)
      .flush({ appVersion: '0123456789abcdef0123456789abcdef01234567' });
    await fixture.whenStable();

    const version = (fixture.nativeElement as HTMLElement).querySelector(
      '[data-testid="app-version"]',
    );
    expect(version?.textContent?.trim()).toBe('Version 0123456');
  });

  it('keeps a version tag as it is and ignores anything else', () => {
    expect(appVersion('v1.4.0')).toEqual({ short: 'v1.4.0' });
    expect(appVersion('')).toBeNull();
    expect(appVersion('<script>')).toBeNull();
    expect(appVersion(42)).toBeNull();
  });
});
