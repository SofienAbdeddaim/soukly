import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { UiProBadge } from './pro-badge';

@Component({
  imports: [UiProBadge],
  template: '<ui-pro-badge>Pro vérifié</ui-pro-badge>',
})
class Host {}

describe('UiProBadge', () => {
  it('shows the text with a decorative icon', () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const badge: HTMLElement = fixture.nativeElement.querySelector('ui-pro-badge');
    expect(badge.textContent?.trim()).toBe('Pro vérifié');
    expect(badge.querySelector('svg')?.getAttribute('aria-hidden')).toBe('true');
  });
});
