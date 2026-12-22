import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { UiLogoMark } from './logo-mark';
import { LOGO_S_PATH, LOGO_TAG_PATH, logoSvg } from './logo-shapes';

@Component({
  imports: [UiLogoMark],
  template: `<ui-logo-mark [size]="32" />`,
})
class Host {}

describe('UiLogoMark', () => {
  it('draws the tag and the "S" at the requested size, hidden from screen readers', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const svg = (fixture.nativeElement as HTMLElement).querySelector('svg') as SVGSVGElement;
    expect(svg.getAttribute('width')).toBe('32');
    expect(svg.getAttribute('aria-hidden')).toBe('true');
    const paths = Array.from(svg.querySelectorAll('path')).map((path) => path.getAttribute('d'));
    expect(paths).toEqual([LOGO_TAG_PATH, LOGO_S_PATH]);
  });
});

describe('logoSvg', () => {
  it('draws a standalone SVG with the requested tile', () => {
    const svg = logoSvg({ size: 512, tile: 'rounded', scale: 0.8 });
    expect(svg).toMatch(/^<svg xmlns="http:\/\/www.w3.org\/2000\/svg" width="512" height="512"/);
    expect(svg).toContain('rx="22"');
    expect(svg).toContain('translate(10 10) scale(0.8)');
    expect(svg).toContain(LOGO_S_PATH);
  });

  it('cuts the hole and the "S" out of a one-colour mark', () => {
    const svg = logoSvg({ size: 24, mono: '#fff' });
    expect(svg).toContain('<mask id="soukly-cut">');
    expect(svg).not.toContain('#f2b33d');
  });
});
