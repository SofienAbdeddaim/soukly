import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { shellI18nTesting } from '../testing/shell-i18n-testing';
import { InstallBanner } from './install-banner';
import { InstallMode, InstallPrompt } from './install-prompt';

@Component({ template: '' })
class Page {}

describe('InstallBanner', () => {
  async function setup(url: string, mode: InstallMode, lang: 'fr' | 'ar' = 'fr') {
    const prompt = {
      mode: signal<InstallMode>(mode),
      install: vi.fn(() => Promise.resolve()),
      snooze: vi.fn(),
    };
    TestBed.configureTestingModule({
      imports: [InstallBanner, shellI18nTesting(lang)],
      providers: [
        provideRouter([{ path: '**', component: Page }]),
        { provide: InstallPrompt, useValue: prompt },
      ],
    });
    await TestBed.inject(Router).navigateByUrl(url);
    const fixture = TestBed.createComponent(InstallBanner);
    await fixture.whenStable();
    return { fixture, prompt, element: fixture.nativeElement as HTMLElement };
  }

  it('offers the install with the browser dialog on a catalog page', async () => {
    const { element, prompt } = await setup('/fr/search', 'prompt');

    const banner = element.querySelector('[data-testid="install-banner"]');
    expect(banner?.textContent).toContain("Installez l'application Soukly");
    const buttons = Array.from(element.querySelectorAll('button'));
    expect(buttons.map((button) => button.textContent?.trim())).toEqual(['Installer', 'Plus tard']);

    buttons[0].click();
    expect(prompt.install).toHaveBeenCalledOnce();
    buttons[1].click();
    expect(prompt.snooze).toHaveBeenCalledOnce();
  });

  it('explains the Share menu on iPhone, without an install button', async () => {
    const { element } = await setup('/ar', 'ios', 'ar');

    expect(element.textContent).toContain('إضافة إلى الشاشة الرئيسية');
    const buttons = Array.from(element.querySelectorAll('button'));
    expect(buttons.map((button) => button.textContent?.trim())).toEqual(['ليس الآن']);
    expect(element.querySelector('[data-testid="install-share-icon"]')).not.toBeNull();
  });

  it('points to the address bar in Chrome on iPhone, without an install button', async () => {
    const { element } = await setup('/fr', 'ios-chrome');

    expect(element.textContent).toContain("dans la barre d'adresse en haut");
    expect(element.querySelector('[data-testid="install-share-icon"]')).not.toBeNull();
    expect(element.querySelectorAll('button')).toHaveLength(1);
  });

  it('explains the browser menu on other phones, and the real browser inside Facebook', async () => {
    const manual = await setup('/fr', 'manual');
    expect(manual.element.textContent).toContain("Ajouter à l'écran d'accueil");
    expect(manual.element.querySelectorAll('button')).toHaveLength(1);

    TestBed.resetTestingModule();
    const inApp = await setup('/fr', 'in-app');
    expect(inApp.element.textContent).toContain('Ouvrir dans le navigateur');
  });

  it('never interrupts the publish form or the account screens', async () => {
    const publish = await setup('/fr/publish/new', 'prompt');
    expect(publish.element.querySelector('[data-testid="install-banner"]')).toBeNull();

    TestBed.resetTestingModule();
    const account = await setup('/en/account/login?returnUrl=%2Fen', 'prompt');
    expect(account.element.querySelector('[data-testid="install-banner"]')).toBeNull();
  });

  it('never covers the contact bar of a listing page, but shows on the results', async () => {
    const listing = await setup('/ar/listings/7c0e0d6e-1f43-4c2b-9a51-2f6c1b8a9d10', 'ios');
    expect(listing.element.querySelector('[data-testid="install-banner"]')).toBeNull();

    TestBed.resetTestingModule();
    const results = await setup('/fr/search?q=velo', 'ios');
    expect(results.element.querySelector('[data-testid="install-banner"]')).not.toBeNull();
  });

  it('shows nothing when there is nothing to offer', async () => {
    const { element } = await setup('/fr', null);

    expect(element.querySelector('[data-testid="install-banner"]')).toBeNull();
  });
});
