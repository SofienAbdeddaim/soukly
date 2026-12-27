import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { UnreadConversations } from '@soukly/messaging-data';
import { rootI18nTesting } from '../../../testing';
import { BottomNav, opensKeyboard } from './bottom-nav';

describe('BottomNav', () => {
  async function setup() {
    TestBed.configureTestingModule({
      imports: [BottomNav, rootI18nTesting('fr')],
      providers: [
        provideRouter([]),
        { provide: UnreadConversations, useValue: { start: () => undefined, count: signal(0) } },
      ],
    });
    const fixture = TestBed.createComponent(BottomNav);
    await fixture.whenStable();
    return fixture;
  }

  const offset = () => document.documentElement.style.getPropertyValue('--bottom-nav-offset');

  afterEach(() => document.body.replaceChildren());

  it('hides while a text field has the focus, so a tap that closes the keyboard stays on the page', async () => {
    const fixture = await setup();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav') as HTMLElement;
    const description = document.body.appendChild(document.createElement('textarea'));
    const title = document.body.appendChild(document.createElement('input'));
    expect(nav.hidden).toBe(false);

    description.focus();
    fixture.detectChanges();
    expect(nav.hidden).toBe(true);
    expect(offset()).toBe('0px');

    // From one field to another the keyboard stays open
    title.focus();
    fixture.detectChanges();
    expect(nav.hidden).toBe(true);

    title.blur();
    fixture.detectChanges();
    expect(nav.hidden).toBe(false);
    expect(offset()).toBe('');
  });

  it('stays for the fields that open no keyboard', async () => {
    const fixture = await setup();
    const nav = (fixture.nativeElement as HTMLElement).querySelector('nav') as HTMLElement;
    const checkbox = document.body.appendChild(document.createElement('input'));
    checkbox.type = 'checkbox';

    checkbox.focus();
    fixture.detectChanges();

    expect(nav.hidden).toBe(false);
  });

  it('tells which elements open the keyboard', () => {
    const input = (type: string, readOnly = false) =>
      Object.assign(document.createElement('input'), { type, readOnly });
    const cases: [Element | null, boolean][] = [
      [document.createElement('textarea'), true],
      [input('text'), true],
      [input('number'), true],
      [input('radio'), false],
      [input('text', true), false],
      [document.createElement('select'), false],
      [document.createElement('button'), false],
      [null, false],
    ];
    expect(cases.map(([element]) => opensKeyboard(element))).toEqual(
      cases.map(([, expected]) => expected),
    );
  });
});
