import { describe, expect, it } from 'vitest';
import { loginPathFor, safeReturnTo } from '../lib/returnTo';

describe('returnTo open-redirect protection (AC-202)', () => {
  it('accepts same-origin relative paths', () => {
    expect(safeReturnTo('/orders')).toBe('/orders');
    expect(safeReturnTo('/orders?page=2')).toBe('/orders?page=2');
    expect(safeReturnTo('/listings/abc#reviews')).toBe('/listings/abc#reviews');
  });

  it('discards absolute, scheme-relative and backslash paths', () => {
    expect(safeReturnTo('//evil.example')).toBeNull();
    expect(safeReturnTo('https://evil.example')).toBeNull();
    expect(safeReturnTo('javascript:alert(1)')).toBeNull();
    expect(safeReturnTo('/\\evil.example')).toBeNull();
    expect(safeReturnTo('/\tevil')).toBeNull();
    expect(safeReturnTo('orders')).toBeNull();
    expect(safeReturnTo('')).toBeNull();
  });

  it('builds an encoded login path or falls back to /login', () => {
    expect(loginPathFor('/orders?page=2')).toBe('/login?returnTo=%2Forders%3Fpage%3D2');
    expect(loginPathFor('//evil.example')).toBe('/login');
  });
});
