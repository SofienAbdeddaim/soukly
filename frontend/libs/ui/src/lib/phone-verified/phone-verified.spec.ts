import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { UiPhoneVerified } from './phone-verified';

@Component({
  imports: [UiPhoneVerified],
  template: '<ui-phone-verified>Téléphone vérifié</ui-phone-verified>',
})
class Host {}

describe('UiPhoneVerified', () => {
  it('shows the text with a decorative icon', () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const mark: HTMLElement = fixture.nativeElement.querySelector('ui-phone-verified');
    expect(mark.textContent?.trim()).toBe('Téléphone vérifié');
    expect(mark.querySelector('svg')?.getAttribute('aria-hidden')).toBe('true');
  });
});
