import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { problem } from '../../test/moderationFixtures';
import type { CatalogDetail } from '../catalog/catalogTypes';

const listing: CatalogDetail = {
  id: 'listing-1',
  title: 'Vintage camera',
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  saleMode: 'FIXED_PRICE',
  price: { amountMinor: 2500, currency: 'EUR' },
  currentHighBid: null,
  bidCount: 0,
  endsAt: null,
  timeRemainingSeconds: null,
  postedAt: '2026-12-01T10:00:00Z',
  rating: null,
  commentCount: 0,
  reserveMet: true,
  seller: { id: 'seller-1', displayName: 'Jane Seller', city: 'Berlin', contact: null },
  category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
  primaryImageUrl: null,
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: true,
};

const reporterSession = {
  user: { id: 'user-1', displayName: 'Report User', roles: ['USER'] as Array<'USER'> },
  accessToken: 'test-token',
};

const ownerSession = {
  user: { id: 'seller-1', displayName: 'Jane Seller', roles: ['USER' as const, 'SELLER' as const] },
  accessToken: 'test-token',
};

function stubListing() {
  server.use(
    http.get('/api/v1/catalog/listings/:id', () => HttpResponse.json(listing)),
  );
}

describe('report a listing (AC-189)', () => {
  it('submits a report and shows the OPEN status', async () => {
    stubListing();
    let payload: unknown = null;
    server.use(
      http.post('/api/v1/reports', async ({ request }) => {
        payload = await request.json();
        return HttpResponse.json(
          { id: 'report-1', status: 'OPEN', createdAt: new Date().toISOString() },
          { status: 201 },
        );
      }),
    );
    renderApp(['/listings/listing-1/report'], { session: reporterSession });
    const browser = userEvent.setup();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Report a listing' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();

    await browser.selectOptions(screen.getByLabelText(/Reason/), 'FRAUD');
    await browser.type(screen.getByLabelText(/Details/), 'Asks for payment outside the marketplace.');
    await browser.click(screen.getByRole('button', { name: 'Submit report' }));

    expect(await screen.findByText('Report received')).toBeInTheDocument();
    expect(screen.getByText('OPEN')).toBeInTheDocument();
    expect(payload).toMatchObject({
      listingId: 'listing-1',
      reasonCode: 'FRAUD',
      details: 'Asks for payment outside the marketplace.',
    });
    expect(screen.queryByRole('button', { name: 'Submit report' })).not.toBeInTheDocument();
  });

  it('shows a field error and summary when no reason is chosen', async () => {
    stubListing();
    let posted = false;
    server.use(
      http.post('/api/v1/reports', () => {
        posted = true;
        return HttpResponse.json({ id: 'report-1', status: 'OPEN', createdAt: '' }, { status: 201 });
      }),
    );
    renderApp(['/listings/listing-1/report'], { session: reporterSession });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Submit report' }));
    expect((await screen.findAllByText('Choose a reason for the report.')).length).toBeGreaterThan(0);
    expect(screen.getByLabelText(/Reason/)).toHaveAttribute('aria-invalid', 'true');
    expect(posted).toBe(false);
  });

  it('keeps the form and maps a duplicate report', async () => {
    stubListing();
    server.use(
      http.post('/api/v1/reports', () => problem(409, 'MARKETPLACE_DUPLICATE_REPORT')),
    );
    renderApp(['/listings/listing-1/report'], { session: reporterSession });
    const browser = userEvent.setup();

    await browser.selectOptions(await screen.findByLabelText(/Reason/), 'SPAM');
    await browser.click(screen.getByRole('button', { name: 'Submit report' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('You already reported this listing. Moderators are reviewing it.');
    await waitFor(() => expect(document.activeElement).toContainElement(alert));
    expect(screen.getByLabelText(/Reason/)).toHaveValue('SPAM');
    expect(screen.getByRole('button', { name: 'Submit report' })).toBeInTheDocument();
  });

  it('is absent for the listing owner', async () => {
    stubListing();
    renderApp(['/listings/listing-1/report'], { session: ownerSession });

    expect(await screen.findByText('You cannot report your own listing')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Submit report' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/Reason/)).not.toBeInTheDocument();
  });

  it('redirects anonymous visitors to the login page', async () => {
    stubListing();
    const rendered = renderApp(['/listings/listing-1/report']);
    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/login'));
    expect(rendered.getLocation().search).toContain('returnTo=%2Flistings%2Flisting-1%2Freport');
  });

  it('shows the report link on listing detail only for authenticated non-owners', async () => {
    server.use(
      http.get('/api/v1/catalog/listings/:id', () => HttpResponse.json(listing)),
      http.get('/api/v1/listings/:id/bids', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    const first = renderApp(['/listings/listing-1'], { session: reporterSession });
    expect(await screen.findByRole('link', { name: 'Report this listing' })).toHaveAttribute(
      'href',
      '/listings/listing-1/report',
    );
    first.unmount();

    renderApp(['/listings/listing-1'], { session: ownerSession });
    expect(await screen.findByRole('heading', { level: 1, name: 'Vintage camera' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Report this listing' })).not.toBeInTheDocument();
  });
});
