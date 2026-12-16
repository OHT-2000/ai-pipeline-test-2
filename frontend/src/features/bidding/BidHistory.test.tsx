import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { expectNoSeriousViolations } from '../../test/axe';
import { BidHistory } from './BidHistory';

const page = {
  content: [
    {
      amount: { amountMinor: 1700, currency: 'EUR' },
      placedAt: '2026-12-15T11:00:00Z',
      bidderDisplayName: 'J***e',
    },
    {
      amount: { amountMinor: 1600, currency: 'EUR' },
      placedAt: '2026-12-15T10:00:00Z',
      bidderDisplayName: 'T***t',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
};

describe('bid history (AC-081)', () => {
  it('lists accepted bids with masked bidder names', async () => {
    server.use(http.get('/api/v1/catalog/listings/listing-1/bids', () => HttpResponse.json(page)));
    render(<BidHistory listingId="listing-1" />);

    expect(await screen.findByRole('heading', { level: 2, name: 'Bid history' })).toBeInTheDocument();
    expect(await screen.findByText(/17,00/)).toBeInTheDocument();
    expect(screen.getByText(/J\*\*\*e/)).toBeInTheDocument();
    expect(screen.getByText(/T\*\*\*t/)).toBeInTheDocument();
    expect(screen.getAllByRole('listitem')).toHaveLength(2);
    await expectNoSeriousViolations(document.body);
  });

  it('shows an empty state when there are no bids', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1/bids', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    render(<BidHistory listingId="listing-1" />);

    expect(await screen.findByText('No bids yet.')).toBeInTheDocument();
  });

  it('shows a safe error message when the history cannot be loaded', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1/bids', () =>
        HttpResponse.json(
          { status: 503, code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE', detail: 'down', instance: 'c' },
          { status: 503, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    render(<BidHistory listingId="listing-1" />);

    expect(await screen.findByText('Bid history unavailable')).toBeInTheDocument();
  });
});
