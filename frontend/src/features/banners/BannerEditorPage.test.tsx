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

function bannerPage(content: BannerAdminView[]) {
  return { content, page: 0, size: 100, totalElements: content.length, totalPages: content.length ? 1 : 0 };
}

function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'Error', ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin banner editor (AC-127)', () => {
  it('shows a validation summary, field errors and preserves entered values', async () => {
    let posted = false;
    server.use(
      http.post('/api/v1/admin/banners', () => {
        posted = true;
        return problem(500, 'MARKETPLACE_INTERNAL_ERROR');
      }),
    );
    const user = userEvent.setup();

    renderApp(['/admin/banners/new'], { session: ADMIN });

    await user.type(screen.getByLabelText(/Title/), 'My banner');
    await user.type(screen.getByLabelText(/Alt text/), 'tiny');
    await user.type(screen.getByLabelText(/Target URL/), 'http://insecure.test/sale');
    await user.click(screen.getByRole('button', { name: 'Create banner' }));

    expect(await screen.findByText('3 errors need your attention')).toBeInTheDocument();
    expect(screen.getAllByText('Alt text must be between 5 and 200 characters.').length).toBeGreaterThan(0);
    expect(
      screen.getAllByText('Use an absolute https URL of at most 2048 characters.').length,
    ).toBeGreaterThan(0);
    expect(screen.getAllByText('Upload a banner image.').length).toBeGreaterThan(0);
    expect(screen.getByLabelText(/Title/)).toHaveValue('My banner');
    const summary = screen.getByText('3 errors need your attention').closest('[tabindex="-1"]');
    await waitFor(() => expect(document.activeElement).toBe(summary));
    expect(posted).toBe(false);

    const titleField = screen.getByLabelText(/Title/);
    await user.clear(titleField);
    await user.type(titleField, 'Spring');
    expect(titleField).toHaveValue('Spring');
    expect(document.activeElement).toBe(titleField);
  });

  it('saves an edited banner with the loaded version and returns to the list', async () => {
    let sentVersion: string | null = null;
    let sentTitle = '';
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.put('/api/v1/admin/banners/:id', async ({ request }) => {
        sentVersion = new URL(request.url).searchParams.get('version');
        const body = (await request.json()) as { title?: string };
        sentTitle = body.title ?? '';
        return HttpResponse.json({ ...BANNER, title: sentTitle, version: 2 });
      }),
    );
    const user = userEvent.setup();

    const rendered = renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
    const title = await screen.findByDisplayValue('Winter sale');
    await user.clear(title);
    await user.type(title, 'Spring sale');
    await user.click(screen.getByRole('button', { name: 'Save banner' }));

    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/admin/banners'));
    expect(sentVersion).toBe('1');
    expect(sentTitle).toBe('Spring sale');
  });

  it('keeps values and offers a reload on a version conflict', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.put('/api/v1/admin/banners/:id', () => problem(409, 'MARKETPLACE_VERSION_CONFLICT')),
    );
    const user = userEvent.setup();

    renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
    const title = await screen.findByDisplayValue('Winter sale');
    await user.clear(title);
    await user.type(title, 'My preserved title');
    await user.click(screen.getByRole('button', { name: 'Save banner' }));

    expect(await screen.findByText('This banner changed in another session')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload banner' })).toBeInTheDocument();
    expect(screen.getByDisplayValue('My preserved title')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Reload banner' }));
    await waitFor(() =>
      expect(screen.queryByText('This banner changed in another session')).not.toBeInTheDocument(),
    );
    expect(screen.getByDisplayValue('My preserved title')).toBeInTheDocument();
  });

  it('maps a server validation problem back onto the form fields', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
      http.put('/api/v1/admin/banners/:id', () =>
        problem(400, 'MARKETPLACE_VALIDATION_FAILED', {
          errors: [{ field: 'targetUrl', message: 'The target host is not allowed.' }],
        }),
      ),
    );
    const user = userEvent.setup();

    renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
    await screen.findByDisplayValue('Winter sale');
    await user.click(screen.getByRole('button', { name: 'Save banner' }));

    expect(await screen.findByText('1 error needs your attention')).toBeInTheDocument();
    expect(screen.getAllByText('The target host is not allowed.').length).toBeGreaterThan(0);
  });

  for (const [status, code, message] of [
    [413, 'MARKETPLACE_PAYLOAD_TOO_LARGE', 'The request is too large. Reduce the content and try again.'],
    [429, 'MARKETPLACE_RATE_LIMITED', 'Too many requests. Try again shortly.'],
    [503, 'MARKETPLACE_DEPENDENCY_UNAVAILABLE', 'The service is temporarily unavailable. Your changes were not saved.'],
  ] as const) {
    it(`maps a ${status} save failure and preserves values`, async () => {
      server.use(
        http.get('/api/v1/admin/banners', () => HttpResponse.json(bannerPage([BANNER]))),
        http.put('/api/v1/admin/banners/:id', () => problem(status, code)),
      );
      const user = userEvent.setup();

      renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
      const title = await screen.findByDisplayValue('Winter sale');
      await user.clear(title);
      await user.type(title, 'Preserved after failure');
      await user.click(screen.getByRole('button', { name: 'Save banner' }));

      expect(await screen.findByText('Banner could not be saved')).toBeInTheDocument();
      expect(screen.getByText(message)).toBeInTheDocument();
      expect(screen.getByLabelText(/Title/)).toHaveValue('Preserved after failure');
    });
  }

  it('shows a not-found state for a missing banner', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => problem(404, 'MARKETPLACE_NOT_FOUND')),
    );

    renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
    expect(await screen.findByText('Banner not available')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Edit banner' })).toBeInTheDocument();
  });

  it('guards navigation away from a dirty editor', async () => {
    const user = userEvent.setup();
    renderApp(['/admin/banners/new'], { session: ADMIN });

    await user.type(screen.getByLabelText(/Title/), 'Unsaved banner');
    await user.click(screen.getByRole('link', { name: 'Back to banners' }));

    expect(await screen.findByText('Discard unsaved changes?')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByLabelText(/Title/)).toHaveValue('Unsaved banner');
  });

  it('shows the no-access page for a forbidden request', async () => {
    server.use(
      http.get('/api/v1/admin/banners', () => problem(403, 'MARKETPLACE_FORBIDDEN')),
    );

    renderApp(['/admin/banners/b1/edit'], { session: ADMIN });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });
});
