import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';
import type { ListingManageView } from './listingTypes';

const session: Session = {
  user: { id: 'seller-1', email: 'seller@example.test', displayName: 'Sam Seller', roles: ['USER', 'SELLER'] },
  accessToken: 'access-seller',
};

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const draft: ListingManageView = {
  id: 'listing-1',
  status: 'DRAFT',
  version: 0,
  title: 'Vintage camera',
  description: 'A fully working vintage camera with a leather case.',
  category,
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

function problem(status: number, code: string, detail: string, errors: unknown[] = []) {
  return HttpResponse.json(
    { status, code, detail, errors, instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

async function fillValidForm() {
  const browser = userEvent.setup();
  await browser.type(screen.getByLabelText(/^Title/), 'Vintage camera');
  await browser.type(
    screen.getByLabelText(/^Description/),
    'A fully working vintage camera with a leather case.',
  );
  await browser.selectOptions(screen.getByLabelText(/^Category/), 'cat-1');
  await browser.type(screen.getByLabelText(/^Price/), '25.00');
}

describe('listing editor (AC-049, AC-050)', () => {
  it('renders the editor fields and character counters', async () => {
    server.use(http.get('/api/v1/categories', () => HttpResponse.json([category])));
    renderApp(['/sell/new'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Create a listing' })).toBeInTheDocument();
    expect(screen.getByLabelText(/^Title/)).toBeInTheDocument();
    expect(screen.getByLabelText(/^Description/)).toBeInTheDocument();
    expect(screen.getByLabelText(/^Category/)).toBeInTheDocument();
    expect(screen.getByText('0/120')).toBeInTheDocument();
    expect(screen.getByText('0/4000')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Publish listing' })).toBeInTheDocument();
  });

  it('shows a linked error summary and preserves values when publish prerequisites fail', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.post('/api/v1/listings', () => HttpResponse.json(draft, { status: 201 })),
      http.post('/api/v1/listings/listing-1/publish', () =>
        problem(422, 'MARKETPLACE_LISTING_NOT_PUBLISHABLE', 'The listing is not publishable', [
          { field: 'images', message: 'Add at least one image before publishing.' },
        ]),
      ),
    );
    renderApp(['/sell/new'], { session });
    await fillValidForm();
    const browser = userEvent.setup();
    await browser.click(screen.getByRole('button', { name: 'Publish listing' }));

    expect(await screen.findByText('Add at least one image before publishing.')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Title/)).toHaveValue('Vintage camera');
    expect(screen.getByLabelText(/^Price/)).toHaveValue('25.00');
    await waitFor(() => expect(screen.getByText('Add at least one image before publishing.').closest('div[tabindex="-1"]')).toHaveFocus());
  });

  it('shows a reload action on a stale version and keeps the draft values', async () => {
    server.use(
      http.get('/api/v1/categories', () => HttpResponse.json([category])),
      http.get('/api/v1/listings/listing-1/manage', () => HttpResponse.json(draft)),
      http.put('/api/v1/listings/listing-1', () =>
        problem(409, 'MARKETPLACE_VERSION_CONFLICT', 'The listing was changed by another request'),
      ),
    );
    renderApp(['/sell/listing-1/edit'], { session });
    expect(await screen.findByRole('heading', { level: 1, name: 'Edit a listing' })).toBeInTheDocument();
    const browser = userEvent.setup();
    await browser.clear(screen.getByLabelText(/^Title/));
    await browser.type(screen.getByLabelText(/^Title/), 'Updated camera title');
    await browser.click(screen.getByRole('button', { name: 'Save draft' }));

    expect(await screen.findByRole('button', { name: 'Reload listing' })).toBeInTheDocument();
    expect(screen.getByLabelText(/^Title/)).toHaveValue('Updated camera title');
  });

  it('renders the seller workspace status tabs and listing state', async () => {
    server.use(
      http.get('/api/v1/listings/mine', () =>
        HttpResponse.json({ content: [draft], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
      ),
    );
    renderApp(['/sell'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Seller workspace' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Draft' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Active' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Archived' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Suspended' })).toBeInTheDocument();
    expect(screen.getByText('Vintage camera')).toBeInTheDocument();
  });
});
