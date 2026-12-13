import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  ApiError,
  ERROR_MESSAGES,
  GENERIC_ERROR_MESSAGE,
  formatMoneyMinor,
  messageForCode,
  problemToApiError,
} from '../lib/errors';

const SPEC_PATH = resolve(process.cwd(), '../specifications/contracts/error-codes.md');

function canonicalCodes(): string[] {
  const source = readFileSync(SPEC_PATH, 'utf8');
  return Array.from(new Set(source.match(/MARKETPLACE_[A-Z_]+/g) ?? []));
}

describe('error catalogue (AC-012)', () => {
  it('maps every canonical code from the error contract', () => {
    const codes = canonicalCodes();
    expect(codes.length).toBeGreaterThan(50);
    const missing = codes.filter((code) => !(code in ERROR_MESSAGES));
    expect(missing).toEqual([]);
  });

  it('has no mapping for a code that is not in the contract', () => {
    const codes = new Set(canonicalCodes());
    const extra = Object.keys(ERROR_MESSAGES).filter((code) => !codes.has(code));
    expect(extra).toEqual([]);
  });

  it('uses a generic fallback for unknown codes', () => {
    expect(messageForCode('MARKETPLACE_SOMETHING_NEW', 400)).toBe(GENERIC_ERROR_MESSAGE);
    expect(messageForCode('MARKETPLACE_SOMETHING_NEW', 500)).toBe(GENERIC_ERROR_MESSAGE);
    expect(messageForCode('toString', 400)).toBe(GENERIC_ERROR_MESSAGE);
    expect(messageForCode('__proto__', 400)).toBe(GENERIC_ERROR_MESSAGE);
  });

  it('keeps copy free of raw enums, SQL, class names, stack traces and internal ids', () => {
    const forbidden = [
      /\b(USER|SELLER|MODERATOR|ADMIN|DRAFT|ACTIVE|ARCHIVED|PAID|COMPLETED|AWAITING_PAYMENT)\b/,
      /\bSELECT\b|\bINSERT\b|\bUPDATE\b|\bDELETE FROM\b/i,
      /java\.|com\.marketplace|Exception|\bat [a-z]+\.[a-z]+\./,
      /\bnull\b|\bundefined\b/,
      /<[^>]+>/,
    ];
    for (const [code, message] of Object.entries(ERROR_MESSAGES)) {
      expect(message.length, code).toBeGreaterThan(0);
      for (const pattern of forbidden) {
        expect(message, `${code} matched ${pattern}`).not.toMatch(pattern);
      }
    }
  });
});

describe('problem+json mapping (AC-012)', () => {
  it('maps a bid-too-low problem with the minimum from meta', () => {
    const error = problemToApiError(
      {
        code: 'MARKETPLACE_BID_TOO_LOW',
        status: 409,
        title: 'Bid too low',
        detail: 'The minimum acceptable bid is 1050 minor units.',
        instance: 'corr-1',
        meta: { minimumAcceptableAmountMinor: 1050 },
      },
      409,
    );
    expect(error).toBeInstanceOf(ApiError);
    expect(error.code).toBe('MARKETPLACE_BID_TOO_LOW');
    expect(error.status).toBe(409);
    expect(error.message).toBe('Your bid is too low. The minimum is 10,50\u00a0€.');
    expect(error.correlationId).toBe('corr-1');
  });

  it('uses the generic safe message for an unmapped code and keeps the correlation id', () => {
    const error = problemToApiError(
      { code: 'MARKETPLACE_UNHEARD_OF', status: 400, detail: 'Internal detail' },
      400,
      'corr-2',
    );
    expect(error.message).toBe(GENERIC_ERROR_MESSAGE);
    expect(error.message).not.toContain('Internal detail');
    expect(error.correlationId).toBe('corr-2');
  });

  it('never shows server prose for 5xx responses', () => {
    const error = problemToApiError(
      {
        code: 'MARKETPLACE_INTERNAL_ERROR',
        status: 500,
        detail: 'SQLState 23505 relation users constraint',
      },
      500,
      'corr-3',
    );
    expect(error.message).not.toContain('SQLState');
    expect(error.message).toBe(ERROR_MESSAGES.MARKETPLACE_INTERNAL_ERROR);
  });

  it('normalizes a malformed code and instance instead of trusting them', () => {
    const error = problemToApiError(
      { code: 42 as unknown as string, instance: 7 as unknown as string, status: 400 },
      400,
      'corr-safe',
    );
    expect(error.code).toBe('UNKNOWN');
    expect(error.correlationId).toBe('corr-safe');
    expect(error.message).toBe(GENERIC_ERROR_MESSAGE);
  });

  it('sanitizes validation violations and drops malformed entries', () => {
    const error = problemToApiError(
      {
        code: 'MARKETPLACE_VALIDATION_FAILED',
        status: 400,
        errors: [
          { field: 'email', message: '<b>Invalid</b> email' },
          { field: '', message: 'orphan' },
          { field: 'password', message: 42 },
        ],
      },
      400,
    );
    expect(error.violations).toEqual([{ field: 'email', message: 'Invalid email' }]);
  });

  it('formats minor units as EUR with a comma decimal and non-breaking space', () => {
    expect(formatMoneyMinor(123456)).toBe('1 234,56\u00a0€');
    expect(formatMoneyMinor(1050)).toBe('10,50\u00a0€');
  });
});
