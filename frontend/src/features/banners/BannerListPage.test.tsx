import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import type { Session } from '../../lib/auth';
import type { BannerAdminView } from './bannerTypes';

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
  maxClicks: 100,
  startsAt: '2026-12-01T00:00:00Z',
  endsAt: '2026-12-31T00:00:00Z',
  createdBy: 'admin-1',
  createdAt: '2026-11-01T00:00:00Z',
  updatedAt: '2026-11-01T00:00:00Z',
  deletedAt: null,
  deleted: false,
  version: 1,
};

function page(content: BannerAdminView[]) {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: content.length > 0 ? 1 : 0 };
}

function problem(status: number, code: string) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'Error' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin banner list (AC-127)', () => {
  it('lists banners with edit, statistics and delete actions', async () => {
    server.use(http.get('/api/v1/admin/banners', () => HttpResponse.json(page([BANNER]))));

    renderApp(['/admin/banners'], { session: ADMIN });

    expect(await screen.findByRole('heading', { level: 1, name: 'Banners' })).toBeInTheDocument();
    expect((await screen.findAllByText('Winter sale')).length).toBeGreaterThan(0);
    expect(screen.getAllByRole('link', { name: 'Edit' })[0]).toHaveAttribute(
      'href',
      '/admin/banners/b1/edit',
    );
    expect(screen.getAllByRole('link', { name: 'Statistics' })[0]).toHaveAttribute(
      'href',
      '/admin/banners/b1/stats',
    );
    expect(screen.getAllByRole('button', { name: 'Delete' })[0]!).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'New banner' })).toHaveAttribute(
      'href',
      '/admin/banners/new',
    );
  });

  it('shows an empty state when no banners exist', async () => {
    renderApp(['/admin/banners'], { session: ADMIN });
    expect(await screen.findByText('No banners yet')).toBeInTheDocument();
  });

  it('shows the no-access page on a forbidden admin request', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => problem(403, 'MARKETPLACE_FORBIDDEN')),
    );

    renderApp(['/admin/banners'], { session: ADMIN });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });

  it('deletes a banner after confirmation and refreshes the list', async () => {
    let items = [BANNER];
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(page(items))),
      http.delete('/api/v1/admin/banners/:id', () => {
        items = [];
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();

    renderApp(['/admin/banners'], { session: ADMIN });
    await screen.findAllByText('Winter sale');
    await user.click(screen.getAllByRole('button', { name: 'Delete' })[0]!);
    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Delete banner' }));

    await waitFor(() => expect(screen.getByText('No banners yet')).toBeInTheDocument());
    expect(screen.getByText('Banner deleted')).toBeInTheDocument();
  });

  it('offers a retry when the list request fails', async () => {
    let attempts = 0;
    server.use(
      http.get('/api/v1/admin/banners', () => {
        attempts += 1;
        return problem(503, 'MARKETPLACE_DEPENDENCY_UNAVAILABLE');
      }),
    );

    renderApp(['/admin/banners'], { session: ADMIN });
    expect(await screen.findByText('Banners unavailable')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(attempts).toBe(1);
  });
});
