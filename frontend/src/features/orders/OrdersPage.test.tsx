import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { OrderPage, OrderView } from './orderTypes';

const session = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] as Array<'USER' | 'SELLER' | 'MODERATOR' | 'ADMIN'> },
  accessToken: 'test-token',
};

const order: OrderView = {
  id: 'order-1',
  status: 'AWAITING_PAYMENT',
  origin: 'BUY_NOW',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  buyer: { id: 'buyer-1', displayName: 'Buyer One' },
  seller: { id: 'seller-1', displayName: 'Jane D.' },
  itemPrice: { amountMinor: 2500, currency: 'EUR' },
  fee: { amountMinor: 0, currency: 'EUR' },
  total: { amountMinor: 2500, currency: 'EUR' },
  paymentDueAt: '2026-12-17T12:00:00Z',
  paidAt: null,
  completedAt: null,
  createdAt: '2026-12-15T12:00:00Z',
  counterpartyContact: null,
  payment: null,
  canRate: false,
  rating: null,
};

const page: OrderPage = {
  content: [
    {
      id: order.id,
      status: order.status,
      origin: order.origin,
      listingId: order.listingId,
      listingTitle: order.listingTitle,
      itemPrice: order.itemPrice,
      fee: order.fee,
      total: order.total,
      paymentDueAt: order.paymentDueAt,
      createdAt: order.createdAt,
      counterparty: order.seller,
    },
  ],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

function problem(status: number, code: string, detailText: string) {
  return HttpResponse.json(
    { status, code, detail: detailText, errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('orders (AC-088, AC-090, AC-098, AC-099, AC-150, AC-153)', () => {
  it('lists purchases with status, total and payment due time', async () => {
    server.use(http.get('/api/v1/orders', () => HttpResponse.json(page)));
    renderApp(['/orders'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Orders' })).toBeInTheDocument();
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    expect(screen.getAllByText('Awaiting payment').length).toBeGreaterThan(0);
    expect(screen.getByText(/25,00/)).toBeInTheDocument();
    expect(screen.getByText(/Payment due/)).toBeInTheDocument();
  });

  it('pays an order after confirmation and reveals counterparty contact', async () => {
    const paid: OrderView = {
      ...order,
      status: 'PAID',
      paidAt: '2026-12-15T13:00:00Z',
      counterpartyContact: { email: 'jane@example.test', phone: '+491234567890' },
      payment: { provider: 'SIMULATED', status: 'CAPTURED', capturedAt: '2026-12-15T13:00:00Z' },
    };
    server.use(
      http.get('/api/v1/orders/order-1', () => HttpResponse.json(order)),
      http.post('/api/v1/orders/order-1/payment', ({ request }) => {
        expect(request.headers.get('Idempotency-Key')).toBeTruthy();
        return HttpResponse.json(paid);
      }),
    );
    renderApp(['/orders/order-1'], { session });

    const browser = userEvent.setup();
    await browser.click(await screen.findByRole('button', { name: 'Pay now' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Pay now' }));

    expect((await screen.findAllByText('Paid')).length).toBeGreaterThan(0);
    expect(await screen.findByText('jane@example.test')).toBeInTheDocument();
    expect(screen.getByText(/Payment captured/)).toBeInTheDocument();
  });

  it('shows the safe payment-window message and keeps the order state', async () => {
    server.use(
      http.get('/api/v1/orders/order-1', () => HttpResponse.json(order)),
      http.post('/api/v1/orders/order-1/payment', () =>
        problem(409, 'MARKETPLACE_PAYMENT_WINDOW_CLOSED', 'closed'),
      ),
    );
    renderApp(['/orders/order-1'], { session });

    const browser = userEvent.setup();
    await browser.click(await screen.findByRole('button', { name: 'Pay now' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Pay now' }));

    expect(await screen.findByText('The payment window has closed. The order can no longer be paid.')).toBeInTheDocument();
    expect(screen.getAllByText('Awaiting payment').length).toBeGreaterThan(0);
    expect(screen.queryByRole('button', { name: 'Pay now' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload order' })).toBeInTheDocument();
  });

  it('shows the rating form only for an eligible buyer and saves one rating', async () => {
    const completed: OrderView = {
      ...order,
      status: 'COMPLETED',
      paidAt: '2026-12-15T13:00:00Z',
      completedAt: '2026-12-15T14:00:00Z',
      counterpartyContact: { email: 'jane@example.test', phone: '+491234567890' },
      canRate: true,
    };
    server.use(
      http.get('/api/v1/orders/order-1', () => HttpResponse.json(completed)),
      http.post('/api/v1/orders/order-1/rating', () =>
        HttpResponse.json(
          { orderId: 'order-1', listingId: 'listing-1', stars: 5, createdAt: '2026-12-15T15:00:00Z' },
          { status: 201 },
        ),
      ),
    );
    renderApp(['/orders/order-1'], { session });

    expect(await screen.findByRole('heading', { name: 'Rate this purchase' })).toBeInTheDocument();
    const browser = userEvent.setup();
    expect(screen.getByRole('button', { name: 'Submit rating' })).toBeDisabled();
    await browser.click(screen.getByRole('button', { name: '5 stars' }));
    await browser.click(screen.getByRole('button', { name: 'Submit rating' }));

    await waitFor(() => expect(screen.getByText('Thanks — your rating was saved.')).toBeInTheDocument());
    expect(screen.queryByRole('heading', { name: 'Rate this purchase' })).not.toBeInTheDocument();
  });
});
