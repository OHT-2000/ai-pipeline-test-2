import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { InquiryPage, InquirySummary } from './inquiryTypes';

const session = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] as Array<'USER' | 'SELLER'> },
  accessToken: 'test-token',
};

const summary: InquirySummary = {
  id: 'thread-1',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  status: 'OPEN',
  lastActivityAt: '2026-12-15T13:00:00Z',
  createdAt: '2026-12-15T12:00:00Z',
  viewerRole: 'buyer',
  canClose: false,
  counterparty: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin' },
};

function page(content: InquirySummary[], totalPages = 1): InquiryPage {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages };
}

function problem(status: number, code: string) {
  return HttpResponse.json(
    { status, code, detail: 'problem', errors: [], instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('inquiries list (AC-107, AC-164, AC-220)', () => {
  it('lists the buyer threads with last activity and switches to seller threads', async () => {
    server.use(
      http.get('/api/v1/inquiries', ({ request }) => {
        const role = new URL(request.url, 'http://localhost').searchParams.get('role');
        return HttpResponse.json(
          role === 'seller'
            ? page([{ ...summary, id: 'thread-2', viewerRole: 'seller', counterparty: { id: 'buyer-2', displayName: 'Buyer Two', city: null } }])
            : page([summary]),
        );
      }),
    );
    const rendered = renderApp(['/inquiries'], { session });
    const browser = userEvent.setup();

    expect(await screen.findByRole('heading', { level: 1, name: 'Inquiries' })).toBeInTheDocument();
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    expect(screen.getByText(/Seller: Jane D./)).toBeInTheDocument();
    expect(screen.getByText(/Last activity/)).toBeInTheDocument();
    expect(screen.getByText('Open')).toBeInTheDocument();

    await browser.click(screen.getByRole('button', { name: 'As seller' }));
    await waitFor(() => expect(rendered.getLocation().search).toContain('role=seller'));
    expect(await screen.findByText(/Buyer: Buyer Two/)).toBeInTheDocument();
  });

  it('shows the empty state when the participant has no conversations', async () => {
    server.use(http.get('/api/v1/inquiries', () => HttpResponse.json(page([]))));
    renderApp(['/inquiries'], { session });

    expect(await screen.findByText('No conversations yet.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Browse the catalog' })).toBeInTheDocument();
  });

  it('shows a safe error and paginates', async () => {
    let call = 0;
    server.use(
      http.get('/api/v1/inquiries', () => {
        call += 1;
        return call === 1
          ? problem(500, 'MARKETPLACE_INTERNAL_ERROR')
          : HttpResponse.json({ ...page([summary], 2), page: 1 });
      }),
    );
    const rendered = renderApp(['/inquiries'], { session });

    expect(await screen.findByRole('alert')).toHaveTextContent('Something went wrong');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Next' }));
    await waitFor(() => expect(rendered.getLocation().search).toContain('page=1'));
  });
});
