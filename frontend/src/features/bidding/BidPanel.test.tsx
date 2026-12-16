import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { expectNoSeriousViolations } from '../../test/axe';
import type { CatalogDetail } from '../catalog/catalogTypes';

const seller = {
  id: 'seller-1',
  displayName: 'Jane D.',
  city: 'Berlin',
  contact: null,
};

function detail(overrides: Partial<CatalogDetail> = {}): CatalogDetail {
  return {
    id: 'listing-1',
    title: 'Vintage camera',
    primaryImageUrl: null,
    saleMode: 'AUCTION',
    price: null,
    currentHighBid: { amountMinor: 1500, currency: 'EUR' },
    bidCount: 2,
    endsAt: '2030-01-01T12:00:00Z',
    timeRemainingSeconds: 3600,
    postedAt: '2026-12-01T10:00:00Z',
    rating: null,
    commentCount: 0,
    reserveMet: true,
    seller,
    category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
    description: 'A fully working vintage camera with a leather case.',
    condition: 'GOOD',
    status: 'ACTIVE',
    images: [],
    auction: {
      startPrice: { amountMinor: 1000, currency: 'EUR' },
      buyNowPrice: { amountMinor: 5000, currency: 'EUR' },
      minimumIncrement: { amountMinor: 100, currency: 'EUR' },
      endsAt: '2030-01-01T12:00:00Z',
      status: 'OPEN',
      currentHighBid: { amountMinor: 1500, currency: 'EUR' },
      bidCount: 2,
    },
    comments: [],
    canBid: true,
    canBuyNow: true,
    ...overrides,
  };
}

const bidsPage = {
  content: [
    {
      amount: { amountMinor: 1500, currency: 'EUR' },
      placedAt: '2026-12-15T10:05:00Z',
      bidderDisplayName: 'J***e',
    },
    {
      amount: { amountMinor: 1000, currency: 'EUR' },
      placedAt: '2026-12-15T10:00:00Z',
      bidderDisplayName: 'T***t',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
};

const buyerSession = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER' as const] },
  accessToken: 'test-token',
};

function problem(status: number, code: string, meta?: Record<string, unknown>, headers?: Record<string, string>) {
  return HttpResponse.json(
    { status, code, detail: code, errors: [], instance: 'corr-1', ...(meta ? { meta } : {}) },
    { status, headers: { 'Content-Type': 'application/problem+json', ...(headers ?? {}) } },
  );
}

function useDetail(value: CatalogDetail) {
  server.use(
    http.get('/api/v1/catalog/listings/listing-1', () => HttpResponse.json(value)),
    http.get('/api/v1/catalog/listings/listing-1/bids', () => HttpResponse.json(bidsPage)),
  );
}

describe('auction panel (AC-065, AC-081, AC-082)', () => {
  it('renders current bid, bid count, minimum next bid, end time, countdown and buy-now', async () => {
    useDetail(detail());
    renderApp(['/listings/listing-1'], { session: buyerSession });

    expect(await screen.findByRole('heading', { level: 1, name: 'Vintage camera' })).toBeInTheDocument();
    expect(screen.getByText('Current bid')).toBeInTheDocument();
    expect(screen.getByTestId('current-bid')).toHaveTextContent(/15,00/);
    expect(screen.getByTestId('bid-count')).toHaveTextContent('2');
    expect(screen.getByText('Minimum next bid')).toBeInTheDocument();
    expect(screen.getAllByText(/16,00/).length).toBeGreaterThan(0);
    expect(screen.getByText('Ends')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Buy now for 50,00/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place bid' })).toBeEnabled();
    expect(screen.queryByText(/reserve price/i)).not.toBeInTheDocument();
    expect(await screen.findByText('Bid history')).toBeInTheDocument();
    expect(await screen.findByText(/J\*\*\*e/)).toBeInTheDocument();
    await expectNoSeriousViolations(document.body);
  });

  it('disables bidding for anonymous visitors and offers a sign-in link with returnTo', async () => {
    useDetail(detail());
    renderApp(['/listings/listing-1'], { session: null });

    expect(await screen.findByText('Sign in to bid on this auction.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    const link = screen.getByRole('link', { name: 'Sign in to bid' });
    expect(link).toHaveAttribute('href', '/login?returnTo=%2Flistings%2Flisting-1');
  });

  it('explains that the seller cannot bid on the own listing', async () => {
    useDetail(detail());
    renderApp(['/listings/listing-1'], {
      session: { user: { id: 'seller-1', displayName: 'Jane D.', roles: ['USER', 'SELLER'] }, accessToken: 't' },
    });

    expect(await screen.findByText('You cannot bid on your own listing')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place bid' })).toBeDisabled();
  });

  it('disables the action and explains that the auction ended', async () => {
    useDetail(
      detail({
        status: 'EXPIRED',
        timeRemainingSeconds: 0,
        auction: {
          startPrice: { amountMinor: 1000, currency: 'EUR' },
          buyNowPrice: null,
          minimumIncrement: { amountMinor: 100, currency: 'EUR' },
          endsAt: '2026-12-15T12:00:00Z',
          status: 'CLOSED_UNSOLD',
          currentHighBid: null,
          bidCount: 0,
        },
        currentHighBid: null,
        bidCount: 0,
        canBid: false,
        canBuyNow: false,
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    expect(await screen.findByText('This auction has ended.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    expect(screen.queryByRole('button', { name: /Buy now for/ })).not.toBeInTheDocument();
  });

  it('accepts a bid, updates the panel and announces the acceptance', async () => {
    useDetail(detail());
    let receivedKey: string | null = null;
    server.use(
      http.post('/api/v1/listings/listing-1/bids', ({ request }) => {
        receivedKey = request.headers.get('Idempotency-Key');
        return HttpResponse.json(
          {
            bid: {
              id: 'bid-9',
              amount: { amountMinor: 1600, currency: 'EUR' },
              status: 'ACTIVE',
              placedAt: '2026-12-15T11:00:00Z',
            },
            currentHighBid: { amountMinor: 1600, currency: 'EUR' },
            bidCount: 3,
            minimumNextBid: { amountMinor: 1700, currency: 'EUR' },
          },
          { status: 201 },
        );
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    const amount = await screen.findByLabelText(/Your bid/);
    await userEvent.type(amount, '16,00');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    await waitFor(() => expect(screen.getByTestId('current-bid')).toHaveTextContent(/16,00/));
    expect(screen.getByTestId('bid-count')).toHaveTextContent('3');
    expect(screen.getByText('Bid accepted')).toBeInTheDocument();
    expect(receivedKey).toMatch(/[0-9a-f-]{36}/);
    expect(amount).toHaveFocus();
  });

  it('shows the new minimum from meta, preserves the amount and focuses the field on a too-low bid', async () => {
    useDetail(detail());
    server.use(
      http.post('/api/v1/listings/listing-1/bids', () =>
        problem(409, 'MARKETPLACE_BID_TOO_LOW', { minimumAcceptableAmountMinor: 1600 }),
      ),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    const amount = await screen.findByLabelText(/Your bid/);
    await userEvent.type(amount, '15,50');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    expect(
      (await screen.findAllByText(/Your bid is too low. The minimum is 16,00/)).length,
    ).toBeGreaterThan(0);
    expect(screen.getByTestId('bid-announcement')).toHaveTextContent(
      /Your bid is too low. The minimum is 16,00/,
    );
    expect(amount).toHaveValue('15,50');
    expect(amount).toHaveFocus();
    expect(screen.getByTestId('current-bid')).toHaveTextContent(/15,00/);
  });

  it('reports an outbid race with the current high bid from meta', async () => {
    useDetail(detail());
    server.use(
      http.post('/api/v1/listings/listing-1/bids', () =>
        problem(409, 'MARKETPLACE_BID_OUTBID', { currentHighAmountMinor: 1500 }),
      ),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    const amount = await screen.findByLabelText(/Your bid/);
    await userEvent.type(amount, '1500');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    expect(
      (await screen.findAllByText(/Another bid was placed first. The current high bid is 15,00/))
        .length,
    ).toBeGreaterThan(0);
    expect(screen.getByTestId('bid-announcement')).toHaveTextContent(
      /Another bid was placed first. The current high bid is 15,00/,
    );
    expect(amount).toHaveFocus();
  });

  it('prompts sign-in when the session expired', async () => {
    useDetail(detail());
    server.use(http.post('/api/v1/listings/listing-1/bids', () => problem(401, 'MARKETPLACE_UNAUTHENTICATED')));
    renderApp(['/listings/listing-1'], { session: buyerSession });

    const amount = await screen.findByLabelText(/Your bid/);
    await userEvent.type(amount, '16,00');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    expect(await screen.findByText('Sign in required')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sign in' })).toHaveAttribute(
      'href',
      '/login?returnTo=%2Flistings%2Flisting-1',
    );
  });

  it('shows the retry delay and disables the action after a rate limit', async () => {
    useDetail(detail());
    server.use(
      http.post('/api/v1/listings/listing-1/bids', () =>
        problem(429, 'MARKETPLACE_RATE_LIMITED', { retryAfterSeconds: 30 }, { 'Retry-After': '30' }),
      ),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    const amount = await screen.findByLabelText(/Your bid/);
    await userEvent.type(amount, '16,00');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    expect(await screen.findByText(/Too many requests. Try again in 30 seconds./)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Place bid' })).toBeDisabled();
  });

  it('confirms buy-now in a dialog and navigates to the order', async () => {
    useDetail(detail());
    server.use(
      http.post('/api/v1/listings/listing-1/buy-now', () =>
        HttpResponse.json({ id: 'order-1', status: 'AWAITING_PAYMENT' }, { status: 201 }),
      ),
      http.get('/api/v1/orders/order-1', () =>
        HttpResponse.json(
          {
            id: 'order-1',
            status: 'AWAITING_PAYMENT',
            origin: 'BUY_NOW',
            listingId: 'listing-1',
            listingTitle: 'Vintage camera',
            buyer: { id: 'buyer-1', displayName: 'Buyer One' },
            seller: { id: 'seller-1', displayName: 'Jane D.' },
            itemPrice: { amountMinor: 5000, currency: 'EUR' },
            fee: { amountMinor: 0, currency: 'EUR' },
            total: { amountMinor: 5000, currency: 'EUR' },
            paymentDueAt: '2030-01-03T12:00:00Z',
            paidAt: null,
            completedAt: null,
            createdAt: '2030-01-01T12:00:00Z',
            counterpartyContact: null,
            payment: null,
            canRate: false,
            rating: null,
          },
          { status: 200 },
        ),
      ),
    );
    const result = renderApp(['/listings/listing-1'], { session: buyerSession });

    await userEvent.click(await screen.findByRole('button', { name: /Buy now for 50,00/ }));
    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: /Buy now for 50,00/ }));

    await waitFor(() => expect(result.getLocation().pathname).toBe('/orders/order-1'));
  });

  it('refreshes the authoritative detail so reserveMet clears after a successful bid', async () => {
    let bidPlaced = false;
    const beforeBid = detail({ reserveMet: false });
    const afterBid = detail({
      reserveMet: true,
      currentHighBid: { amountMinor: 1600, currency: 'EUR' },
      bidCount: 3,
    });
    server.use(
      http.get('/api/v1/catalog/listings/listing-1', () =>
        HttpResponse.json(bidPlaced ? afterBid : beforeBid),
      ),
      http.get('/api/v1/catalog/listings/listing-1/bids', () => HttpResponse.json(bidsPage)),
      http.post('/api/v1/listings/listing-1/bids', () => {
        bidPlaced = true;
        return HttpResponse.json(
          {
            bid: {
              id: 'bid-9',
              amount: { amountMinor: 1600, currency: 'EUR' },
              status: 'ACTIVE',
              placedAt: '2026-12-15T11:00:00Z',
            },
            currentHighBid: { amountMinor: 1600, currency: 'EUR' },
            bidCount: 3,
            minimumNextBid: { amountMinor: 1700, currency: 'EUR' },
          },
          { status: 201 },
        );
      }),
    );
    renderApp(['/listings/listing-1'], { session: buyerSession });

    expect(await screen.findByText('Reserve not met')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/Your bid/), '16,00');
    await userEvent.click(screen.getByRole('button', { name: 'Place bid' }));

    await waitFor(() => expect(screen.queryByText('Reserve not met')).not.toBeInTheDocument());
    expect(screen.getByTestId('current-bid')).toHaveTextContent(/16,00/);
  });

  it('renders reserve-not-met without exposing the reserve amount', async () => {
    useDetail(detail({ reserveMet: false }));
    renderApp(['/listings/listing-1'], { session: buyerSession });

    expect(await screen.findByText('Reserve not met')).toBeInTheDocument();
    expect(document.body.textContent ?? '').not.toMatch(/reserve price/i);
  });
});
