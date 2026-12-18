import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { expectNoSeriousViolations } from '../../test/axe';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: { id: 'admin-1', email: 'admin@example.test', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'access-admin',
};

const exportRow = {
  id: 'request-export',
  userId: 'user-2',
  type: 'EXPORT',
  status: 'COMPLETED',
  requestedAt: '2026-02-01T09:00:00Z',
  completedAt: '2026-02-01T09:00:01Z',
  cancelledAt: null,
  graceEndsAt: null,
  deferralReason: null,
  updatedAt: '2026-02-01T09:00:01Z',
};

const requestedExportRow = {
  ...exportRow,
  status: 'REQUESTED',
  completedAt: null,
  updatedAt: '2026-02-01T09:00:00Z',
};

const erasureRow = {
  id: 'request-erasure',
  userId: 'user-3',
  type: 'ERASURE',
  status: 'REQUESTED',
  requestedAt: '2026-02-02T09:00:00Z',
  completedAt: null,
  cancelledAt: null,
  graceEndsAt: '2026-03-04T09:00:00Z',
  deferralReason: null,
  updatedAt: '2026-02-02T09:00:00Z',
};

function page(content: unknown[]) {
  return { content, page: 0, size: 20, totalElements: content.length, totalPages: 1 };
}

function problem(status: number, code: string, detail: string) {
  return HttpResponse.json(
    { status, code, detail, instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin privacy requests (AC-195, AC-230)', () => {
  it('lists request metadata only and stays axe clean', async () => {
    server.use(http.get('/api/v1/admin/privacy/requests', () => HttpResponse.json(page([requestedExportRow, erasureRow]))));
    const { container } = renderApp(['/admin/privacy'], { session });

    expect(await screen.findByRole('heading', { name: 'Privacy requests', level: 1 })).toBeInTheDocument();
    const table = await screen.findByRole('table', { name: 'Privacy requests' });
    expect(within(table).getByText('user-2')).toBeInTheDocument();
    expect(within(table).getByText('user-3')).toBeInTheDocument();
    expect(within(table).getByText('EXPORT')).toBeInTheDocument();
    expect(within(table).getAllByText('REQUESTED').length).toBeGreaterThan(0);
    expect(within(table).getAllByRole('button', { name: 'Complete' })).toHaveLength(1);
    expect(screen.getByLabelText('Privacy request cards')).toBeInTheDocument();
    expect(screen.queryByText(/data\.json/i)).not.toBeInTheDocument();

    await expectNoSeriousViolations(container);
  });

  it('completes an export request and announces the new status', async () => {
    let current = requestedExportRow;
    server.use(
      http.get('/api/v1/admin/privacy/requests', () => HttpResponse.json(page([current]))),
      http.patch('/api/v1/admin/privacy/requests/request-export', async ({ request }) => {
        const body = (await request.json()) as { status: string };
        current = { ...current, status: body.status, updatedAt: '2026-02-03T09:00:00Z' };
        return HttpResponse.json(current);
      }),
    );
    renderApp(['/admin/privacy'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: 'Privacy requests' });
    await browser.click(within(table).getByRole('button', { name: 'Complete' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/does not remove or change any data/i)).toBeInTheDocument();
    await browser.click(within(dialog).getByRole('button', { name: 'Complete request' }));

    expect((await screen.findAllByText(/Privacy request completed\./)).length).toBeGreaterThan(0);
    expect(within(table).getByText('COMPLETED')).toBeInTheDocument();
  });

  it('shows a conflict message when the request was already updated', async () => {
    server.use(
      http.get('/api/v1/admin/privacy/requests', () => HttpResponse.json(page([erasureRow]))),
      http.patch('/api/v1/admin/privacy/requests/request-erasure', () =>
        problem(409, 'MARKETPLACE_INVALID_STATE_TRANSITION', 'This request is no longer open'),
      ),
    );
    renderApp(['/admin/privacy'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: 'Privacy requests' });
    await browser.click(within(table).getByRole('button', { name: 'Cancel' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Cancel request' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('This request was already updated. Reload to see the latest state.');
    await waitFor(() => expect(within(dialog).getByText(/Current status: REQUESTED/)).toBeInTheDocument());
  });
});
