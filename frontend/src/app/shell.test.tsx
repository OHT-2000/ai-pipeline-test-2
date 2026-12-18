import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderApp } from '../test/render';
import { expectNoSeriousViolations } from '../test/axe';

describe('application shell (AC-016)', () => {
  it('renders skip link, header, primary navigation, main landmark and footer', async () => {
    renderApp(['/']);

    const skipLink = screen.getByRole('link', { name: /skip to main content/i });
    expect(skipLink).toHaveAttribute('href', '#main');
    expect(screen.getByRole('banner')).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Primary' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Footer' })).toBeInTheDocument();
    expect(screen.getByRole('main')).toHaveAttribute('id', 'main');
    expect(screen.getByRole('contentinfo')).toBeInTheDocument();
    expect(
      within(screen.getByRole('contentinfo')).getByText(/payments are simulated in this demonstration/i),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
    await screen.findByRole('heading', { level: 1, name: 'Marketplace' });
  });

  it('puts the skip link first in the focus order and moves focus to main', async () => {
    const user = userEvent.setup();
    renderApp(['/']);

    const focusable = Array.from(
      document.querySelectorAll<HTMLElement>(
        'a[href], button:not([disabled]), input:not([disabled]), select, textarea, [tabindex]:not([tabindex="-1"])',
      ),
    );
    expect(focusable[0]).toHaveAccessibleName(/skip to main content/i);

    await user.click(screen.getByRole('link', { name: /skip to main content/i }));
    expect(screen.getByRole('main')).toHaveFocus();
  });

  it('moves focus to the page heading and updates the title after navigation', async () => {
    const user = userEvent.setup();
    renderApp(['/']);

    await waitFor(() =>
      expect(screen.getByRole('heading', { level: 1, name: 'Marketplace' })).toHaveFocus(),
    );
    expect(document.title).toBe('Marketplace');

    await user.click(screen.getByRole('link', { name: 'Browse the catalog' }));

    const heading = await screen.findByRole('heading', { level: 1, name: 'Catalog' });
    await waitFor(() => expect(heading).toHaveFocus());
    expect(document.title).toBe('Catalog — Marketplace');
    expect(document.getElementById('route-announcer')?.textContent).toBe('Catalog');
  });

  it('marks the current route in the primary navigation', async () => {
    renderApp(['/orders'], {
      session: {
        user: { id: 'u1', displayName: 'Buyer', roles: ['USER'] },
        accessToken: 'token',
      },
    });
    const nav = screen.getByRole('navigation', { name: 'Primary' });
    expect(within(nav).getByRole('link', { name: 'Orders' })).toHaveAttribute(
      'aria-current',
      'page',
    );
  });

  it('gives every interactive shell element a visible focus style hook', () => {
    renderApp(['/']);
    const css = readFileSync(resolve(process.cwd(), 'src/index.css'), 'utf8');
    expect(css).toMatch(/:focus-visible\s*\{[^}]*outline:\s*2px solid var\(--color-focus\)/);
    expect(css).toMatch(/outline-offset:\s*2px/);

    const header = screen.getByRole('banner');
    for (const element of Array.from(
      header.querySelectorAll<HTMLElement>('a[href], button:not([disabled])'),
    )) {
      const hasFocusRing =
        element.classList.contains('focus-ring') ||
        element.classList.contains('skip-link') ||
        element.closest('.focus-ring') !== null;
      expect(hasFocusRing, element.outerHTML).toBe(true);
    }
  });
});

describe('home actions for signed-in users (AC-013)', () => {
  it('replaces the registration prompt with account and seller actions', async () => {
    renderApp(['/'], {
      session: {
        user: { id: 'u1', displayName: 'Seller', roles: ['SELLER'] },
        accessToken: 'token',
      },
    });
    await screen.findByRole('heading', { level: 1, name: 'Marketplace' });
    expect(screen.queryByRole('link', { name: 'Create an account' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Sell an item' })).toHaveAttribute('href', '/sell/new');
    expect(screen.getByRole('link', { name: 'Create a listing' })).toHaveAttribute(
      'href',
      '/sell/new',
    );
  });
});

describe('accessibility smoke checks (AC-015)', () => {
  it('has no serious or critical axe violations on the home page', async () => {
    renderApp(['/']);
    await screen.findByRole('heading', { level: 1, name: 'Marketplace' });
    await expectNoSeriousViolations(document.body);
  });

  it('has no serious or critical axe violations on the login page', async () => {
    renderApp(['/login']);
    await screen.findByRole('heading', { level: 1, name: 'Log in' });
    await expectNoSeriousViolations(document.body);
  });

  it('has no serious or critical axe violations on the not-found page', async () => {
    renderApp(['/does-not-exist']);
    await screen.findByRole('heading', { level: 1, name: 'Page not found' });
    await expectNoSeriousViolations(document.body);
  });
});

describe('theme (AC-167)', () => {
  it('applies and persists the light and dark themes from the switch', async () => {
    const user = userEvent.setup();
    renderApp(['/']);

    expect(document.documentElement.dataset.theme).toBe('light');
    const switchToDark = screen.getByRole('button', { name: /switch to dark theme/i });
    expect(switchToDark).toHaveAttribute('aria-pressed', 'false');

    await user.click(switchToDark);
    expect(document.documentElement.dataset.theme).toBe('dark');
    expect(window.localStorage.getItem('theme')).toBe('dark');

    const switchToLight = screen.getByRole('button', { name: /switch to light theme/i });
    expect(switchToLight).toHaveAttribute('aria-pressed', 'true');
    await user.click(switchToLight);
    expect(document.documentElement.dataset.theme).toBe('light');
    expect(window.localStorage.getItem('theme')).toBe('light');
  });

  it('loads an external theme bootstrap before the app bundle with no inline script', () => {
    const html = readFileSync(resolve(process.cwd(), 'index.html'), 'utf8');
    const themeScript = html.indexOf('src="/theme-init.js"');
    const appScript = html.indexOf('src="/src/main.tsx"');
    expect(themeScript).toBeGreaterThan(-1);
    expect(appScript).toBeGreaterThan(themeScript);
    expect(html).not.toMatch(/<script(?![^>]*\bsrc=)[^>]*>/);
  });
});
