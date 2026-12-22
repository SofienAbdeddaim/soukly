import { DOCUMENT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { PUBLIC_ORIGIN } from './public-origin';

describe('PUBLIC_ORIGIN', () => {
  it('is the origin of the page by default', () => {
    expect(TestBed.inject(PUBLIC_ORIGIN)).toBe(TestBed.inject(DOCUMENT).location.origin);
  });

  it('can be provided by an app served from another origin', () => {
    TestBed.configureTestingModule({
      providers: [{ provide: PUBLIC_ORIGIN, useValue: 'https://soukly.example' }],
    });
    expect(TestBed.inject(PUBLIC_ORIGIN)).toBe('https://soukly.example');
  });
});
