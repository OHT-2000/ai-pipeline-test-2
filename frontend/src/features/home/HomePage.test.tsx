import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import type { CatalogCard } from '../catalog/catalogTypes';

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

function card(id: string, title: string): CatalogCard {
  return {
    id,
    title,
    primaryImageUrl: null,
    saleMode: 'FIXED_PRICE',
    price: { amountMinor: 2500, currency: 'EUR' },
    currentHighBid: null,
    bidCount: 0,
    endsAt: null,
    timeRemainingSeconds: null,
    postedAt: '2026-03-10T12:00:00Z',
    rating: null,
    commentCount: 0,
    reserveMet: true,
    seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: null },
    category,
  };
}

function problem(status: number, code: string, detail: string) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('home listings', () => {
  it('shows listings from every catalog page', async () => {
    server.use(
      http.get('/api/v1/catalog/listings', ({ request }) => {
        const page = Number(new URL(request.url).searchParams.get('page') ?? 0);
        return HttpResponse.json({
          content: [page === 0 ? card('listing-1', 'Vintage camera') : card('listing-2', 'Desk lamp')],
          page,
          size: 100,
          totalElements: 2,
          totalPages: 2,
        });
      }),
    );

    renderApp(['/']);

    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    expect(await screen.findByText('Desk lamp')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'All listings' })).toBeInTheDocument();
    expect(screen.getByText('2 listings')).toBeInTheDocument();
  });

  it('searches listings from the left sidebar', async () => {
    const user = userEvent.setup();
    const queries: string[] = [];
    server.use(
      http.get('/api/v1/catalog/listings', ({ request }) => {
        const query = new URL(request.url).searchParams.get('query') ?? '';
        queries.push(query);
        const content = query
          ? [card('listing-2', 'Desk lamp')]
          : [card('listing-1', 'Vintage camera'), card('listing-2', 'Desk lamp')];
        return HttpResponse.json({
          content,
          page: 0,
          size: 100,
          totalElements: content.length,
          totalPages: 1,
        });
      }),
    );

    renderApp(['/']);

    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    await user.type(screen.getByRole('searchbox', { name: 'Search listings' }), 'lamp');
    await user.click(screen.getByRole('button', { name: 'Search' }));

    await waitFor(() => expect(screen.queryByText('Vintage camera')).not.toBeInTheDocument());
    expect(screen.getByText('Desk lamp')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Search results' })).toBeInTheDocument();
    expect(queries).toContain('lamp');
  });

  it('shows a retry action when listings cannot be loaded', async () => {
    server.use(
      http.get('/api/v1/catalog/listings', () =>
        problem(503, 'MARKETPLACE_UNAVAILABLE', 'Catalog unavailable'),
      ),
    );

    renderApp(['/']);

    expect(await screen.findByText('Listings unavailable')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });
});
