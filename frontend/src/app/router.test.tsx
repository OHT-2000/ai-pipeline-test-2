import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import { renderApp } from '../test/render';
import type { Session } from '../lib/auth';
import type { Role } from '../lib/roles';

const session = (roles: Role[]): Session => ({
  user: { id: 'user-1', displayName: 'Test User', roles },
  accessToken: 'token-1',
});

describe('route protection and role gates (AC-202)', () => {
  it('redirects an anonymous protected route to login with the return path', async () => {
    const rendered = renderApp(['/orders?page=2']);
    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/login'));
    expect(rendered.getLocation().search).toContain('returnTo=%2Forders%3Fpage%3D2');
  });

  it('redirects an anonymous role-gated route to login', async () => {
    const rendered = renderApp(['/admin']);
    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/login'));
    expect(rendered.getLocation().search).toContain('returnTo=%2Fadmin');
  });

  it('shows the no-access page for a USER on an admin route', async () => {
    renderApp(['/admin'], { session: session(['USER']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Admin' })).not.toBeInTheDocument();
  });

  it('shows the no-access page for a MODERATOR on an admin route', async () => {
    renderApp(['/admin/users'], { session: session(['MODERATOR']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });

  it('allows a MODERATOR into moderation but not admin', async () => {
    const { unmount } = renderApp(['/moderation'], { session: session(['MODERATOR']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'Moderation' })).toBeInTheDocument();
    unmount();

    renderApp(['/admin'], { session: session(['MODERATOR']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });

  it('allows an ADMIN into both admin and moderation', async () => {
    const { unmount } = renderApp(['/admin'], { session: session(['ADMIN']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'Admin' })).toBeInTheDocument();
    unmount();

    renderApp(['/moderation'], { session: session(['ADMIN']) });
    expect(await screen.findByRole('heading', { level: 1, name: 'Moderation' })).toBeInTheDocument();
  });
});

describe('route inventory (FR-202)', () => {
  const routes: Array<{ path: string; heading: string; roles?: Role[] }> = [
    { path: '/', heading: 'Marketplace' },
    { path: '/catalog', heading: 'Catalog' },
    { path: '/listings/abc-123', heading: 'Listing' },
    { path: '/login', heading: 'Log in' },
    { path: '/register', heading: 'Create an account' },
    { path: '/forgot-password', heading: 'Reset your password' },
    { path: '/reset-password?token=abc', heading: 'Choose a new password' },
    { path: '/sell', heading: 'Seller workspace', roles: ['SELLER'] },
    { path: '/sell/new', heading: 'Create a listing', roles: ['SELLER'] },
    { path: '/sell/abc/edit', heading: 'Edit a listing', roles: ['SELLER'] },
    { path: '/account', heading: 'Account', roles: ['USER'] },
    { path: '/orders', heading: 'Orders', roles: ['USER'] },
    { path: '/orders/abc', heading: 'Order', roles: ['USER'] },
    { path: '/inquiries', heading: 'Inquiries', roles: ['USER'] },
    { path: '/inquiries/abc', heading: 'Conversation', roles: ['USER'] },
    { path: '/listings/abc/report', heading: 'Report a listing', roles: ['USER'] },
    { path: '/moderation', heading: 'Moderation', roles: ['MODERATOR'] },
    { path: '/moderation/reports/abc', heading: 'Report review', roles: ['MODERATOR'] },
    { path: '/moderation/actions', heading: 'Moderation history', roles: ['MODERATOR'] },
    { path: '/admin', heading: 'Admin', roles: ['ADMIN'] },
    { path: '/admin/users', heading: 'Users', roles: ['ADMIN'] },
    { path: '/admin/categories', heading: 'Categories', roles: ['ADMIN'] },
    { path: '/admin/banners', heading: 'Banners', roles: ['ADMIN'] },
    { path: '/admin/banners/new', heading: 'New banner', roles: ['ADMIN'] },
    { path: '/admin/banners/abc/edit', heading: 'Edit banner', roles: ['ADMIN'] },
    { path: '/admin/banners/abc/stats', heading: 'Banner statistics', roles: ['ADMIN'] },
    { path: '/admin/metrics', heading: 'Metrics', roles: ['ADMIN'] },
    { path: '/admin/audit', heading: 'Audit log', roles: ['ADMIN'] },
    { path: '/admin/privacy', heading: 'Privacy requests', roles: ['ADMIN'] },
    { path: '/privacy', heading: 'Privacy', roles: ['USER'] },
    { path: '/help', heading: 'Help and FAQ' },
    { path: '/terms', heading: 'Terms of use' },
    { path: '/accessibility', heading: 'Accessibility statement' },
    { path: '/unknown/route', heading: 'Page not found' },
  ];

  it.each(routes)('renders $path with the heading "$heading"', async ({ path, heading, roles }) => {
    renderApp([path], { session: roles ? session(roles) : null });
    expect(await screen.findByRole('heading', { level: 1, name: heading })).toBeInTheDocument();
  });
});

describe('deep links and not-found behaviour (AC-011, AC-202)', () => {
  it('renders a deep-linked listing route without a server round trip', async () => {
    renderApp(['/listings/abc-123']);
    const heading = await screen.findByRole('heading', { level: 1, name: 'Listing' });
    await waitFor(() => expect(heading).toHaveFocus());
    expect(screen.getByText(/abc-123/)).toBeInTheDocument();
  });

  it('renders the not-found page for an unknown deep link with a link home', async () => {
    renderApp(['/catalog/123']);
    const heading = await screen.findByRole('heading', { level: 1, name: 'Page not found' });
    expect(screen.getByRole('link', { name: /go to home/i })).toHaveAttribute('href', '/');
    await waitFor(() => expect(heading).toHaveFocus());
    expect(document.title).toBe('Page not found — Marketplace');
  });
});
