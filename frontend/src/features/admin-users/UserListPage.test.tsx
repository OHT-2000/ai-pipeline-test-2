import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: { id: 'admin-1', email: 'admin@example.test', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'access-admin',
};

const bob = {
  id: 'user-2',
  email: 'bob@example.test',
  displayName: 'Bob Seller',
  roles: ['USER', 'SELLER'],
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  lastLoginAt: '2026-02-01T00:00:00Z',
};

const ada = {
  id: 'admin-1',
  email: 'admin@example.test',
  displayName: 'Ada Admin',
  roles: ['USER', 'ADMIN'],
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  lastLoginAt: null,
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

describe('admin user list and role editor (AC-038, AC-039)', () => {
  it('renders users with text role badges and status', async () => {
    server.use(http.get('/api/v1/admin/users', () => HttpResponse.json(page([bob, ada]))));
    renderApp(['/admin/users'], { session });

    const table = await screen.findByRole('table', { name: /users with roles/i });
    expect(within(table).getByText('bob@example.test')).toBeInTheDocument();
    expect(within(table).getByText('Bob Seller')).toBeInTheDocument();
    expect(within(table).getAllByText('SELLER').length).toBeGreaterThan(0);
  });

  it('grants moderator and announces the new role', async () => {
    let current = bob;
    server.use(
      http.get('/api/v1/admin/users', () => HttpResponse.json(page([current, ada]))),
      http.post('/api/v1/admin/users/user-2/roles', async ({ request }) => {
        const body = (await request.json()) as { role: string };
        current = { ...current, roles: [...current.roles, body.role] };
        return HttpResponse.json(current);
      }),
    );
    renderApp(['/admin/users'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: /users with roles/i });
    await browser.click(within(table).getByRole('button', { name: 'Edit roles for Bob Seller' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Grant moderator' }));

    expect(await within(dialog).findByText('moderator granted.')).toBeInTheDocument();
    expect(within(dialog).getByText('MODERATOR')).toBeInTheDocument();
  });

  it('keeps the role and focuses the alert when the last admin cannot be removed', async () => {
    const bobAdmin = { ...bob, roles: ['USER', 'SELLER', 'ADMIN'] };
    server.use(
      http.get('/api/v1/admin/users', () => HttpResponse.json(page([bobAdmin, ada]))),
      http.delete('/api/v1/admin/users/user-2/roles/ADMIN', () =>
        problem(409, 'MARKETPLACE_LAST_ADMIN', 'The last admin cannot be removed'),
      ),
    );
    renderApp(['/admin/users'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: /users with roles/i });
    await browser.click(within(table).getByRole('button', { name: 'Edit roles for Bob Seller' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Revoke admin' }));
    await browser.click(within(dialog).getByRole('button', { name: 'Confirm revoke' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('The last admin cannot be removed.');
    await waitFor(() => expect(alert.parentElement).toHaveFocus());
    expect(within(dialog).getByRole('button', { name: 'Revoke admin' })).toBeInTheDocument();
  });

  it('disables role changes on the signed-in admin with an explanation', async () => {
    server.use(http.get('/api/v1/admin/users', () => HttpResponse.json(page([ada]))));
    renderApp(['/admin/users'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: /users with roles/i });
    await browser.click(within(table).getByRole('button', { name: 'Edit roles for Ada Admin' }));
    const dialog = await screen.findByRole('dialog');

    expect(within(dialog).getByText('You cannot change your own role')).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Revoke admin' })).toBeDisabled();
  });
});
