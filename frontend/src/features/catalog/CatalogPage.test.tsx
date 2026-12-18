import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { CatalogCard, CatalogDetail, CatalogPage } from './catalogTypes';

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const card: CatalogCard = {
  id: 'listing-1',
  title: 'Vintage camera',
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

const page: CatalogPage = {
  content: [card],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

const detail: CatalogDetail = {
  ...card,
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [
    { id: 'image-1', mediaId: 'media-1', previewUrl: '/media/1', primary: true, width: 800, height: 600 },
    { id: 'image-2', mediaId: 'media-2', previewUrl: '/media/2', primary: false, width: 800, height: 600 },
  ],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: { email: 'jane@example.test', phone: '+491234567890' } },
};

function problem(status: number, code: string, detailText: string) {
  return HttpResponse.json(
    { status, code, detail: detailText, errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('catalog page (AC-060, AC-061, AC-062, AC-063, AC-068)', () => {
  it('renders cards and keeps filter state in the URL', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/catalog/listings', () => HttpResponse.json(page)),
    );
    const rendered = renderApp(['/catalog']);

    expect(await screen.findByRole('heading', { level: 1, name: 'Catalog' })).toBeInTheDocument();
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    expect(screen.getByText(/25,00/)).toBeInTheDocument();
    expect(screen.getByText('Jane D. · Berlin')).toBeInTheDocument();
    expect(screen.getByText('0 comments')).toBeInTheDocument();

    const browser = userEvent.setup();
    await browser.selectOptions(screen.getByLabelText('Sort by'), 'price_asc');
    await waitFor(() => expect(rendered.getLocation().search).toContain('sort=price_asc'));

    await browser.type(screen.getByLabelText('Search listings'), 'camera');
    await waitFor(() => expect(rendered.getLocation().search).toContain('query=camera'));
  });

  it('commits a multi-digit price filter without dropping digits', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/catalog/listings', () => HttpResponse.json(page)),
    );
    const rendered = renderApp(['/catalog']);
    const browser = userEvent.setup();
    const input = await screen.findByLabelText('Minimum price (EUR)');

    await browser.type(input, '12.50');
    expect(input).toHaveValue(12.5);
    expect(rendered.getLocation().search).not.toContain('minPriceMinor');

    await browser.tab();
    await waitFor(() => expect(rendered.getLocation().search).toContain('minPriceMinor=1250'));
  });

  it('shows a clear-filters empty state when filters match nothing', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/catalog/listings', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    const rendered = renderApp(['/catalog?query=nothing']);
    expect(await screen.findByText('No listings match these filters.')).toBeInTheDocument();
    await userEvent.setup().click(screen.getAllByRole('button', { name: 'Clear filters' })[0]!);
    await waitFor(() => expect(rendered.getLocation().search).toBe(''));
  });

  it('shows a safe invalid-filter alert with a clear action', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/catalog/listings', () =>
        problem(400, 'MARKETPLACE_INVALID_FILTER', 'Bad filter'),
      ),
    );
    renderApp(['/catalog?sort=bogus']);
    expect(await screen.findByRole('alert')).toHaveTextContent('One or more filters are not valid.');
    expect(screen.getAllByRole('button', { name: 'Clear filters' }).length).toBeGreaterThan(0);
  });

  it('renders the mobile filter trigger and empty catalog state', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/catalog/listings', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    renderApp(['/catalog']);
    expect(await screen.findByText('No listings yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Filters' })).toHaveAttribute('aria-expanded', 'false');
  });
});

describe('listing detail (AC-064, AC-066, AC-067, AC-068, AC-069)', () => {
  it('renders listing, seller contact, images and a keyboard-closable full-size dialog', async () => {
    server.use(http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)));
    renderApp(['/listings/listing-1']);

    expect(await screen.findByRole('heading', { level: 1, name: 'Vintage camera' })).toBeInTheDocument();
    expect(screen.getByText('jane@example.test')).toBeInTheDocument();
    expect(screen.getByText('+491234567890')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'View image 2' })).toBeInTheDocument();

    const browser = userEvent.setup();
    await browser.click(screen.getByRole('button', { name: 'Open image 1 of 2 full size' }));
    expect(await screen.findByRole('dialog', { name: 'Full-size image' })).toBeInTheDocument();
    await browser.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('shows the sign-in prompt and ask-the-seller action when contact is private', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () =>
        HttpResponse.json({ ...detail, seller: { ...detail.seller, contact: null } }),
      ),
    );
    renderApp(['/listings/listing-1']);

    expect(await screen.findByText('This seller has not shared contact details.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign in to ask the seller' })).toBeInTheDocument();
    expect(screen.getByText('Sign in to bid or buy')).toBeInTheDocument();
  });

  it('renders the not-found page for a hidden or unknown listing', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/missing', () =>
        problem(404, 'MARKETPLACE_NOT_FOUND', 'Listing not found'),
      ),
    );
    renderApp(['/listings/missing']);
    expect(await screen.findByRole('heading', { level: 1, name: 'Page not found' })).toBeInTheDocument();
  });
});
