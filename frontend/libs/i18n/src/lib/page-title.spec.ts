import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, TitleStrategy } from '@angular/router';
import { TranslocoTestingModule } from '@jsverse/transloco';
import { DEFAULT_PAGE_TITLE, SouklyTitleStrategy, translatedTitle } from './page-title';

@Component({ template: '' })
class Page {}

describe('page titles', () => {
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [
        TranslocoTestingModule.forRoot({
          langs: {
            fr: { brand: 'Soukly', errors: { 'not-found': { title: 'Page introuvable' } } },
          },
          translocoConfig: { availableLangs: ['fr'], defaultLang: 'fr' },
        }),
      ],
      providers: [
        provideRouter([
          { path: 'fr/missing', component: Page, title: translatedTitle('errors.not-found.title') },
          { path: 'fr/plain', component: Page },
          { path: 'fr/own', component: Page },
        ]),
        { provide: TitleStrategy, useClass: SouklyTitleStrategy },
      ],
    });
    router = TestBed.inject(Router);
    document.title = DEFAULT_PAGE_TITLE;
  });

  it('names the page, then the brand, in the language of the page', async () => {
    await router.navigateByUrl('/fr/missing');
    expect(document.title).toBe('Page introuvable · Soukly');
  });

  it('puts the title of the shell back on a page without a title', async () => {
    await router.navigateByUrl('/fr/missing');
    await router.navigateByUrl('/fr/plain');
    expect(document.title).toBe('Soukly');
  });

  it('leaves alone a title that the next page set itself', async () => {
    await router.navigateByUrl('/fr/missing');
    // A catalogue page sets its own title (Title of platform-browser), as soon as its translations are there.
    document.title = 'Golf 7 · 45 000 DT · Soukly';
    await router.navigateByUrl('/fr/own');
    expect(document.title).toBe('Golf 7 · 45 000 DT · Soukly');
  });
});
