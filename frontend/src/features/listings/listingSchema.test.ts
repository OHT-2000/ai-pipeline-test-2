import { describe, expect, it } from 'vitest';
import {
  buildDraft,
  EMPTY_LISTING,
  FIELD_IDS,
  formFromListing,
  toMinor,
  validateListing,
} from './listingSchema';
import type { ListingManageView } from './listingTypes';

const base = {
  ...EMPTY_LISTING,
  title: 'Vintage camera',
  description: 'A fully working vintage camera with a leather case.',
  categoryId: 'cat-1',
  price: '25.00',
};

describe('listing schema', () => {
  it('parses money in minor units without floating point', () => {
    expect(toMinor('25')).toBe(2500);
    expect(toMinor('25,50')).toBe(2550);
    expect(toMinor('0.01')).toBe(1);
    expect(toMinor('1.234')).toBeNull();
    expect(toMinor('abc')).toBeNull();
  });

  it('accepts a valid fixed-price draft', () => {
    const result = validateListing(base);
    expect(result.errors).toEqual({});
    expect(buildDraft(base)).toMatchObject({
      title: 'Vintage camera',
      price: { amountMinor: 2500, currency: 'EUR' },
      auction: null,
    });
  });

  it('rejects a fixed price outside the approved range', () => {
    expect(validateListing({ ...base, price: '0.00' }).errors[FIELD_IDS.price]).toContain('1.00');
    expect(validateListing({ ...base, price: '1000000.01' }).errors[FIELD_IDS.price]).toContain('1.00');
  });

  it('rejects an auction reserve below start and a buy-now below start plus increment', () => {
    const auction = {
      ...base,
      saleMode: 'AUCTION',
      auctionStart: '10.00',
      auctionIncrement: '1.00',
      auctionReserve: '9.00',
      auctionBuyNow: '10.50',
      auctionEndsAt: new Date(Date.now() + 2 * 60 * 60 * 1000).toISOString().slice(0, 16),
    };
    const errors = validateListing(auction).errors;
    expect(errors[FIELD_IDS.auctionReserve]).toContain('at least the start price');
    expect(errors[FIELD_IDS.auctionBuyNow]).toContain('start price plus increment');
  });

  it('rejects an auction window outside one hour to thirty days', () => {
    const endsAt = new Date(Date.now() + 31 * 24 * 60 * 60 * 1000).toISOString().slice(0, 16);
    const errors = validateListing({
      ...base,
      saleMode: 'AUCTION',
      auctionStart: '10.00',
      auctionIncrement: '1.00',
      auctionEndsAt: endsAt,
    }).errors;
    expect(errors[FIELD_IDS.auctionEndsAt]).toContain('1 hour and 30 days');
  });

  it('rejects auction prices above one million euros', () => {
    const auction = {
      ...base,
      saleMode: 'AUCTION',
      auctionStart: '1000000.01',
      auctionIncrement: '1.00',
      auctionReserve: '1000000.01',
      auctionBuyNow: '1000000.01',
      auctionEndsAt: new Date(Date.now() + 2 * 60 * 60 * 1000).toISOString().slice(0, 16),
    };
    const errors = validateListing(auction).errors;
    expect(errors[FIELD_IDS.auctionStart]).toContain('at most');
    expect(errors[FIELD_IDS.auctionReserve]).toContain('at most');
    expect(errors[FIELD_IDS.auctionBuyNow]).toContain('at most');
  });

  it('round-trips a listing into the form', () => {
    const listing: ListingManageView = {
      id: 'listing-1',
      status: 'DRAFT',
      version: 2,
      title: 'Vintage camera',
      description: 'A fully working vintage camera with a leather case.',
      category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
      condition: 'GOOD',
      saleMode: 'FIXED_PRICE',
      price: { amountMinor: 2500, currency: 'EUR' },
      auction: null,
      images: [],
      publishedAt: null,
      archivedAt: null,
      suspendedReasonCode: null,
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
    };
    expect(formFromListing(listing)).toMatchObject({
      title: 'Vintage camera',
      price: '25.00',
      categoryId: 'cat-1',
      condition: 'GOOD',
    });
  });
});
