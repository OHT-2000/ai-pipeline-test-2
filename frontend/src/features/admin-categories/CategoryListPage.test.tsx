import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: { id: 'admin-1', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'access-admin',
};

const furniture = {
  id: 'cat-1',
  slug: 'furniture',
  name: 'Furniture',
  sortOrder: 10,
  active: true,
};

function problem(status: number, code: string, detail: string) {
  return HttpResponse.json(
    { status, code, detail, instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin categories (AC-173, AC-174, AC-175)', () => {
  it('lists categories and creates a new one', async () => {
    const created = { id: 'cat-2', slug: 'garden', name: 'Garden', sortOrder: 20, active: true };
    server.use(
      http.get('/api/v1/admin/categories', () => HttpResponse.json([furniture])),
      http.post('/api/v1/admin/categories', () => HttpResponse.json(created, { status: 201 })),
    );
    renderApp(['/admin/categories'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: /categories with slug/i });
    expect(within(table).getByText('Furniture')).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'New category' }));
    const dialog = await screen.findByRole('dialog');
    await browser.type(within(dialog).getByLabelText('Slug'), 'garden');
    await browser.type(within(dialog).getByLabelText('Name'), 'Garden');
    await browser.click(within(dialog).getByRole('button', { name: 'Create category' }));

    const refreshedTable = await screen.findByRole('table', { name: /categories with slug/i });
    expect(within(refreshedTable).getByText('Garden')).toBeInTheDocument();
  });

  it('shows the duplicate-slug error and keeps the form values', async () => {
    server.use(
      http.get('/api/v1/admin/categories', () => HttpResponse.json([furniture])),
      http.post('/api/v1/admin/categories', () =>
        problem(409, 'MARKETPLACE_CATEGORY_EXISTS', 'Category slug already exists'),
      ),
    );
    renderApp(['/admin/categories'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'New category' }));
    const dialog = await screen.findByRole('dialog');
    await browser.type(within(dialog).getByLabelText('Slug'), 'furniture');
    await browser.type(within(dialog).getByLabelText('Name'), 'Furniture');
    await browser.click(within(dialog).getByRole('button', { name: 'Create category' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('A category with that name already exists.');
    expect(within(dialog).getByLabelText('Slug')).toHaveValue('furniture');
  });

  it('refuses to delete a category with listings', async () => {
    server.use(
      http.get('/api/v1/admin/categories', () => HttpResponse.json([furniture])),
      http.delete('/api/v1/admin/categories/cat-1', () =>
        problem(409, 'MARKETPLACE_CATEGORY_IN_USE', 'Category has listings and cannot be deleted'),
      ),
    );
    renderApp(['/admin/categories'], { session });
    const browser = userEvent.setup();

    const table = await screen.findByRole('table', { name: /categories with slug/i });
    await browser.click(within(table).getByRole('button', { name: 'Edit Furniture' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Delete category' }));
    await browser.click(within(dialog).getByRole('button', { name: 'Confirm delete' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('This category has listings and cannot be deleted.');
    await waitFor(() => expect(alert.parentElement).toHaveFocus());
    expect(screen.getAllByText('Furniture').length).toBeGreaterThan(0);
  });
});
