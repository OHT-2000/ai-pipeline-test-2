import { describe, expect, it } from 'vitest';
import { fireEvent, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import type { Session } from '../../lib/auth';
import type { BannerAdminView, BannerStatistic } from './bannerTypes';

const ADMIN: Session = {
  user: { id: 'admin-1', displayName: 'Admin', roles: ['ADMIN'] },
  accessToken: 'admin-token',
};

const BANNER: BannerAdminView = {
  id: 'b1',
  title: 'Winter sale',
  mediaId: 'm1',
  imageUrl: '/api/v1/media/m1/content',
  altText: 'Winter sale up to 50%',
  targetUrl: 'https://example.test/sale',
  slot: 'HOME_HERO',
  active: true,
  priority: 10,
  maxClicks: null,
  startsAt: '2026-12-01T00:00:00Z',
  endsAt: '2026-12-31T00:00:00Z',
  createdBy: 'admin-1',
  createdAt: '2026-11-01T00:00:00Z',
  updatedAt: '2026-11-01T00:00:00Z',
  deletedAt: null,
  deleted: false,
  version: 1,
};

const STATS: BannerStatistic[] = [
  { date: '2026-03-10', impressions: 4, clicks: 2 },
  { date: '2026-03-11', impressions: 0, clicks: 0 },
  { date: '2026-03-12', impressions: 1, clicks: 0 },
];

function bannerPage(content: BannerAdminView[]) {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: content.length ? 1 : 0 };
}

function problem(status: number, code: string) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'Error' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin banner statistics (AC-223)', () => {
  it('renders every day in the range including zero days and totals', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.get('/api/v1/admin/banners/:id/stats', () => HttpResponse.json(STATS)),
    );

    renderApp(['/admin/banners/b1/stats'], { session: ADMIN });

    expect(await screen.findByRole('heading', { level: 1, name: 'Banner statistics' })).toBeInTheDocument();
    expect(await screen.findByText(/Winter sale/)).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'Daily banner impressions and clicks' });
    expect(within(table).getAllByRole('row')).toHaveLength(5);
    expect(within(table).getByText('Total')).toBeInTheDocument();
    expect(within(table).getAllByText('0').length).toBeGreaterThan(0);
    expect(within(table).getByText('5')).toBeInTheDocument();
  });

  it('rejects an inverted client-side date range', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.get('/api/v1/admin/banners/:id/stats', () => HttpResponse.json(STATS)),
    );
    const user = userEvent.setup();

    renderApp(['/admin/banners/b1/stats'], { session: ADMIN });
    await screen.findByText(/Winter sale/);
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-03-14' } });
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-03-10' } });
    await user.click(screen.getByRole('button', { name: 'Apply range' }));

    expect(await screen.findByText('Invalid date range')).toBeInTheDocument();
    expect(screen.getByText('The start date must not be after the end date.')).toBeInTheDocument();
  });

  it('shows an error when the server rejects the range', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.get('/api/v1/admin/banners/:id/stats', () =>
        problem(400, 'MARKETPLACE_INVALID_FILTER'),
      ),
    );

    renderApp(['/admin/banners/b1/stats'], { session: ADMIN });
    expect(await screen.findByText('Statistics unavailable')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });

  it('shows a not-found state for a missing banner', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => problem(404, 'MARKETPLACE_NOT_FOUND')),
    );

    renderApp(['/admin/banners/b1/stats'], { session: ADMIN });
    expect(await screen.findByText('Banner not available')).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { level: 1, name: 'Banner statistics' }),
    ).toBeInTheDocument();
  });

  it('shows the no-access page for a forbidden request', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => problem(403, 'MARKETPLACE_FORBIDDEN')),
    );

    renderApp(['/admin/banners/b1/stats'], { session: ADMIN });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });
});
