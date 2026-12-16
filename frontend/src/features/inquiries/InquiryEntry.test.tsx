import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { CatalogDetail } from '../catalog/catalogTypes';
import type { InquiryView } from './inquiryTypes';

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const detail: CatalogDetail = {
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
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
};

const thread: InquiryView = {
  id: 'thread-1',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  status: 'OPEN',
  lastActivityAt: '2026-12-15T12:00:00Z',
  createdAt: '2026-12-15T12:00:00Z',
  closedAt: null,
  viewerRole: 'buyer',
  canClose: false,
  buyer: { id: 'buyer-1', displayName: 'Buyer One', city: null },
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin' },
  messages: [],
};

const buyerSession = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] as Array<'USER' | 'SELLER'> },
  accessToken: 'test-token',
};

const sellerSession = {
  user: { id: 'seller-1', displayName: 'Jane D.', roles: ['USER', 'SELLER'] as Array<'USER' | 'SELLER'> },
  accessToken: 'test-token',
};

describe('ask the seller entry (AC-106, AC-107)', () => {
  it('opens the thread from listing detail for an authenticated non-owner', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)),
      http.post('/api/v1/inquiries', () => HttpResponse.json(thread)),
    );
    const rendered = renderApp(['/listings/listing-1'], { session: buyerSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Ask the seller' }));

    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/inquiries/thread-1'));
  });

  it('prompts anonymous visitors to sign in with returnTo', async () => {
    server.use(http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)));
    renderApp(['/listings/listing-1']);

    const link = await screen.findByRole('link', { name: 'Sign in to ask the seller' });
    expect(link).toHaveAttribute('href', '/login?returnTo=%2Flistings%2Flisting-1');
    expect(screen.queryByRole('button', { name: 'Ask the seller' })).not.toBeInTheDocument();
  });

  it('does not offer the action to the seller who owns the listing', async () => {
    server.use(http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(detail)));
    renderApp(['/listings/listing-1'], { session: sellerSession });

    expect(await screen.findByRole('heading', { name: 'Vintage camera' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ask the seller' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sign in to ask the seller' })).not.toBeInTheDocument();
  });
});
