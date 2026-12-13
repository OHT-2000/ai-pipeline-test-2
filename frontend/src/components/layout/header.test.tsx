import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';
import type { Role } from '../../lib/roles';

const session = (roles: Role[]): Session => ({
  user: { id: 'user-1', displayName: 'Test User', roles },
  accessToken: 'token-1',
});

function primaryLinkLabels(): string[] {
  const nav = screen.getByRole('navigation', { name: 'Primary' });
  return within(nav)
    .getAllByRole('link')
    .map((link) => link.textContent?.trim() ?? '');
}

describe('header actions by role (AC-013, AC-016)', () => {
  it('shows Browse, Log in and Register for anonymous users', () => {
    renderApp(['/']);
    expect(primaryLinkLabels()).toEqual(['Browse']);
    expect(screen.getByRole('link', { name: 'Log in' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Register' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Account menu' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: /switch to (dark|light) theme/i })).toBeInTheDocument();
  });

  it('shows Browse, Orders and Inquiries plus the account menu for a USER', async () => {
    const user = userEvent.setup();
    renderApp(['/'], { session: session(['USER']) });
    expect(primaryLinkLabels()).toEqual(['Browse', 'Orders', 'Inquiries']);
    expect(screen.queryByRole('link', { name: 'Log in' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Register' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Account menu' }));
    const logout = await screen.findByRole('menuitem', { name: 'Log out' });
    expect(logout).toBeInTheDocument();
    expect(logout).toHaveClass('focus-ring');
    expect(logout).not.toHaveClass('outline-none');
    expect(screen.getByRole('menuitem', { name: 'Account' })).toBeInTheDocument();
  });

  it('adds Sell for a SELLER and nothing else', () => {
    renderApp(['/'], { session: session(['SELLER']) });
    expect(primaryLinkLabels()).toEqual(['Browse', 'Orders', 'Inquiries', 'Sell']);
    expect(screen.queryByRole('link', { name: 'Moderation' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Admin' })).not.toBeInTheDocument();
  });

  it('shows Moderation but not Admin for a MODERATOR', () => {
    renderApp(['/'], { session: session(['MODERATOR']) });
    expect(primaryLinkLabels()).toEqual(['Browse', 'Orders', 'Inquiries', 'Sell', 'Moderation']);
    expect(screen.queryByRole('link', { name: 'Admin' })).not.toBeInTheDocument();
  });

  it('shows Moderation and Admin for an ADMIN', () => {
    renderApp(['/'], { session: session(['ADMIN']) });
    expect(primaryLinkLabels()).toEqual([
      'Browse',
      'Orders',
      'Inquiries',
      'Sell',
      'Moderation',
      'Admin',
    ]);
  });
});

describe('mobile navigation drawer (AC-016, AC-166)', () => {
  it('opens with the navigation, traps focus, closes on Escape and restores focus', async () => {
    const user = userEvent.setup();
    renderApp(['/']);

    const menuButton = screen.getByRole('button', { name: 'Open menu' });
    expect(menuButton).toHaveAttribute('aria-controls', 'mobile-menu');
    await user.click(menuButton);

    const drawer = await screen.findByRole('dialog', { name: 'Menu' });
    expect(drawer).toHaveAttribute('id', 'mobile-menu');
    expect(drawer).toHaveAttribute('aria-modal', 'true');
    expect(within(drawer).getByRole('navigation', { name: 'Primary mobile' })).toBeInTheDocument();
    expect(within(drawer).getByRole('link', { name: 'Browse' })).toBeInTheDocument();
    expect(within(drawer).getByRole('link', { name: 'Log in' })).toBeInTheDocument();
    expect(within(drawer).getByRole('link', { name: 'Register' })).toBeInTheDocument();

    await user.tab();
    expect(drawer.contains(document.activeElement)).toBe(true);
    await user.tab();
    expect(drawer.contains(document.activeElement)).toBe(true);

    await user.keyboard('{Escape}');
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(menuButton).toHaveFocus());
  });

  it('shows the role actions in the drawer for an authenticated user', async () => {
    const user = userEvent.setup();
    renderApp(['/'], { session: session(['ADMIN']) });
    await user.click(screen.getByRole('button', { name: 'Open menu' }));
    const drawer = await screen.findByRole('dialog', { name: 'Menu' });
    expect(within(drawer).getByRole('link', { name: 'Admin' })).toBeInTheDocument();
    expect(within(drawer).getByRole('link', { name: 'Moderation' })).toBeInTheDocument();
    expect(within(drawer).getByRole('button', { name: 'Log out' })).toBeInTheDocument();
  });
});

describe('sign out placeholder (AC-016)', () => {
  it('clears the session, announces the sign-out and returns home', async () => {
    const user = userEvent.setup();
    const rendered = renderApp(['/account'], { session: session(['USER']) });

    await user.click(screen.getByRole('button', { name: 'Account menu' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Log out' }));

    expect(await screen.findByText('Signed out')).toBeInTheDocument();
    await waitFor(() => expect(rendered.getLocation().pathname).toBe('/'));
    expect(screen.getByRole('link', { name: 'Log in' })).toBeInTheDocument();
  });
});
