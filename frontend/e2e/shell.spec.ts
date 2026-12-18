import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-002/native-attempt-0005',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

async function capture(page: Page, name: string): Promise<void> {
  await page.screenshot({ path: path.join(screenshotDir, name), fullPage: true });
}

async function expectNoSeriousA11y(page: Page): Promise<void> {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  const serious = results.violations.filter(
    (violation) => violation.impact && SERIOUS.includes(violation.impact),
  );
  expect(
    serious.map((violation) => ({
      id: violation.id,
      impact: violation.impact,
      nodes: violation.nodes.map((node) => node.target),
    })),
  ).toEqual([]);
}

async function expectNoHorizontalOverflow(page: Page): Promise<void> {
  const sizes = await page.evaluate(() => ({
    scrollWidth: document.documentElement.scrollWidth,
    clientWidth: document.documentElement.clientWidth,
  }));
  expect(sizes.scrollWidth, 'horizontal overflow').toBeLessThanOrEqual(sizes.clientWidth + 1);
}

async function stubSession(page: Page, roles: string[]): Promise<void> {
  await page.addInitScript((sessionRoles) => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-user', displayName: 'E2E User', roles: sessionRoles },
      accessToken: 'e2e-token',
    };
  }, roles);
}

function parseRgb(value: string): [number, number, number] {
  const channels = value.match(/[\d.]+/g)?.slice(0, 3).map(Number) ?? [0, 0, 0];
  return [channels[0] ?? 0, channels[1] ?? 0, channels[2] ?? 0];
}

function relativeLuminance([r, g, b]: [number, number, number]): number {
  const linear = [r, g, b].map((channel) => {
    const value = channel / 255;
    return value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * (linear[0] ?? 0) + 0.7152 * (linear[1] ?? 0) + 0.0722 * (linear[2] ?? 0);
}

function contrastRatio(first: string, second: string): number {
  const a = relativeLuminance(parseRgb(first));
  const b = relativeLuminance(parseRgb(second));
  return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
}

test.describe('anonymous shell at desktop and mobile widths', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`home and login render without overflow or serious axe findings (${viewport.name})`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.goto('/');

      await expect(page.getByRole('heading', { level: 1, name: 'Marketplace' })).toBeVisible();
      await expect(page.getByRole('link', { name: /skip to main content/i })).toHaveCount(1);
      await expect(page.getByRole('banner')).toBeVisible();
      await expect(page.getByRole('main')).toBeVisible();
      await expect(page.getByRole('contentinfo')).toContainText(
        'Payments are simulated in this demonstration. No money moves.',
      );
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await capture(page, `home-${viewport.name}.png`);

      await page.goto('/login');
      await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();
      await expect(page.getByLabel('Email')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await capture(page, `login-${viewport.name}.png`);
    });
  }
});

test.describe('header actions by role (AC-013, AC-016)', () => {
  const variants: Array<{ role: string; links: string[]; hidden: string[] }> = [
    { role: 'USER', links: ['Orders', 'Inquiries'], hidden: ['Sell', 'Moderation', 'Admin'] },
    {
      role: 'SELLER',
      links: ['Orders', 'Inquiries', 'Sell'],
      hidden: ['Moderation', 'Admin'],
    },
    {
      role: 'MODERATOR',
      links: ['Orders', 'Inquiries', 'Sell', 'Moderation'],
      hidden: ['Admin'],
    },
    {
      role: 'ADMIN',
      links: ['Orders', 'Inquiries', 'Sell', 'Moderation', 'Admin'],
      hidden: [],
    },
  ];

  for (const variant of variants) {
    test(`${variant.role} sees exactly the approved navigation`, async ({ page }) => {
      await stubSession(page, [variant.role]);
      await page.goto('/');

      const nav = page.getByRole('navigation', { name: 'Primary' });
      await expect(nav.getByRole('link')).toHaveText(variant.links);
      for (const label of variant.hidden) {
        await expect(nav.getByRole('link', { name: label })).toHaveCount(0);
      }
      await expect(page.getByRole('button', { name: 'Account menu' })).toBeVisible();
      await expect(page.getByRole('button', { name: /switch to .* theme/i })).toBeVisible();
      await expect(page.getByRole('link', { name: 'Log in' })).toHaveCount(0);

      await page.getByRole('button', { name: 'Account menu' }).click();
      await expect(page.getByRole('menuitem', { name: 'Log out' })).toBeVisible();
      await page.keyboard.press('Escape');

      if (variant.role === 'ADMIN') {
        await capture(page, 'header-admin-desktop.png');
      }
    });
  }

  test('anonymous users see Log in and Register without a Browse tab', async ({ page }) => {
    await page.goto('/');
    const nav = page.getByRole('navigation', { name: 'Primary' });
    await expect(nav.getByRole('link')).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Log in' })).toBeVisible();
    await expect(page.getByRole('link', { name: 'Register' })).toBeVisible();
    await expect(page.getByRole('button', { name: /switch to .* theme/i })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Account menu' })).toHaveCount(0);
  });
});

test('unknown route renders the not-found page without console errors (AC-011)', async ({
  page,
}) => {
  const errors: string[] = [];
  page.on('console', (message) => {
    if (message.type() === 'error') {
      errors.push(message.text());
    }
  });
  page.on('pageerror', (error) => errors.push(error.message));

  await page.goto('/no-such-page');
  await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Go to home' })).toHaveAttribute('href', '/');
  expect(errors).toEqual([]);
  await capture(page, 'not-found.png');
});

test('a forced render error shows the recoverable error page (AC-017)', async ({ page }) => {
  await page.goto('/?crash=1');
  await expect(page.getByRole('heading', { level: 1, name: 'Something went wrong' })).toBeVisible();
  await expect(page.getByText(/correlation id:/i)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Reload' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Go to home' })).toHaveAttribute('href', '/');
  expect(await page.evaluate(() => document.activeElement?.id)).toBe('route-error-heading');
  await expect(page.getByRole('main')).toBeVisible();
  await capture(page, 'error-boundary.png');
});

test('a mocked 503 shows the persistent retry banner and retry clears it (AC-017)', async ({
  page,
}) => {
  let failing = true;
  await page.route('**/api/v1/health', async (route) => {
    if (failing) {
      await route.fulfill({
        status: 503,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE',
          status: 503,
          instance: 'corr-e2e-503',
        }),
      });
    } else {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ status: 'UP', db: 'UP', version: 'e2e' }),
      });
    }
  });

  await page.goto('/?dependency=1');
  await expect(page.getByText(/the service is temporarily unavailable/i)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Retry' })).toBeVisible();
  await capture(page, 'dependency-banner.png');

  failing = false;
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByText(/the service is temporarily unavailable/i)).toHaveCount(0);
});

test('mocked mapped and unmapped error codes render safely (AC-012)', async ({ page }) => {
  await page.route('**/api/v1/catalog/listings**', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 }),
    }),
  );
  await page.route('**/api/v1/probe*', async (route) => {
    const url = new URL(route.request().url());
    const kind = url.searchParams.get('kind');
    if (kind === 'unknown') {
      await route.fulfill({
        status: 400,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          code: 'MARKETPLACE_UNHEARD_OF',
          status: 400,
          detail: 'server prose must not be rendered',
          instance: 'corr-e2e-unknown',
        }),
      });
    } else {
      await route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          code: 'MARKETPLACE_BID_TOO_LOW',
          status: 409,
          instance: 'corr-e2e-409',
          meta: { minimumAcceptableAmountMinor: 1050 },
        }),
      });
    }
  });

  await page.goto('/?errorprobe=bid');
  const mapped = page.getByRole('alert');
  await expect(mapped).toContainText('Your bid is too low. The minimum is 10,50');
  await expect(mapped).toContainText('Code: MARKETPLACE_BID_TOO_LOW');
  await expect(mapped).toContainText('Correlation id: corr-e2e-409');
  await capture(page, 'error-mapped-409.png');

  await page.goto('/?errorprobe=unknown');
  const unknown = page.getByRole('alert');
  await expect(unknown).toContainText('Something went wrong. Try again.');
  await expect(unknown).toContainText('Code: MARKETPLACE_UNHEARD_OF');
  await expect(unknown).not.toContainText('server prose must not be rendered');
  await capture(page, 'error-unknown-code.png');
});

test('theme switches in both directions and survives reload without a flash (AC-167)', async ({
  page,
}) => {
  await page.goto('/');
  const html = page.locator('html');
  await expect(html).toHaveAttribute('data-theme', 'light');

  await page.getByRole('button', { name: 'Switch to dark theme' }).click();
  await expect(html).toHaveAttribute('data-theme', 'dark');
  const darkBackground = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  expect(darkBackground).toBe('rgb(16, 20, 22)');
  await capture(page, 'home-dark-desktop.png');

  await page.addInitScript(() => {
    document.addEventListener('DOMContentLoaded', () => {
      window.__themeAtDomContentLoaded = document.documentElement.dataset.theme ?? null;
    });
  });
  await page.reload();
  await expect(html).toHaveAttribute('data-theme', 'dark');
  expect(await page.evaluate(() => window.__themeAtDomContentLoaded)).toBe('dark');

  await page.getByRole('button', { name: 'Switch to light theme' }).click();
  await expect(html).toHaveAttribute('data-theme', 'light');
  expect(await page.evaluate(() => window.localStorage.getItem('theme'))).toBe('light');
});

test('control boundaries and focus rings meet 3:1 in both themes (AC-167)', async ({ page }) => {
  await page.goto('/login');

  const idleLink = page.getByRole('link', { name: 'Forgot password?' });
  const idleOutline = await idleLink.evaluate((element) => getComputedStyle(element).outlineColor);
  expect(idleOutline).toBe('rgba(0, 0, 0, 0)');

  const light = await page.getByLabel('Email').evaluate((element) => {
    const style = getComputedStyle(element);
    return { border: style.borderTopColor, background: style.backgroundColor };
  });
  expect(contrastRatio(light.border, light.background)).toBeGreaterThanOrEqual(3);

  const themeSwitch = page.getByRole('button', { name: 'Switch to dark theme' });
  await themeSwitch.focus();
  const ring = await themeSwitch.evaluate((element) => {
    const style = getComputedStyle(element);
    return {
      style: style.outlineStyle,
      width: style.outlineWidth,
      color: style.outlineColor,
      background: getComputedStyle(document.body).backgroundColor,
    };
  });
  expect(ring.style).toBe('solid');
  expect(parseFloat(ring.width)).toBeGreaterThanOrEqual(2);
  expect(contrastRatio(ring.color, ring.background)).toBeGreaterThanOrEqual(3);

  const box = await themeSwitch.boundingBox();
  expect(box?.height ?? 0).toBeGreaterThanOrEqual(44);
  expect(box?.width ?? 0).toBeGreaterThanOrEqual(44);

  await themeSwitch.click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  const dark = await page.getByLabel('Email').evaluate((element) => {
    const style = getComputedStyle(element);
    return { border: style.borderTopColor, background: style.backgroundColor };
  });
  expect(contrastRatio(dark.border, dark.background)).toBeGreaterThanOrEqual(3);
});

test('deep links, protected redirects and role gates (AC-202)', async ({ page }) => {
  await page.goto('/listings/abc-123');
  await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible();
  await expect(page).toHaveURL(/\/listings\/abc-123$/);

  const deepLink = await page.request.get('/catalog/123');
  expect(deepLink.status()).toBe(200);
  expect(deepLink.headers()['content-type']).toContain('text/html');
  expect(await deepLink.text()).toContain('<div id="root"></div>');

  await page.goto('/catalog/123');
  await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible();

  await page.goto('/orders?page=2');
  await expect(page).toHaveURL(/\/login\?returnTo=%2Forders%3Fpage%3D2/);
  await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();

  await page.goto('/admin');
  await expect(page).toHaveURL(/\/login\?returnTo=%2Fadmin/);

  await stubSession(page, ['USER']);
  await page.goto('/admin');
  await expect(page.getByRole('heading', { level: 1, name: 'No access' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Go to home' })).toBeVisible();
  await capture(page, 'no-access.png');
});

test('keyboard-only traversal, skip link and mobile drawer focus trap (AC-166)', async ({
  page,
}) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await page.goto('/');

  const skipLink = page.getByRole('link', { name: /skip to main content/i });
  await skipLink.focus();
  const ring = await skipLink.evaluate((element) => {
    const style = getComputedStyle(element);
    return { style: style.outlineStyle, width: style.outlineWidth };
  });
  expect(ring.style).toBe('solid');
  expect(parseFloat(ring.width)).toBeGreaterThanOrEqual(2);

  await page.keyboard.press('Enter');
  expect(await page.evaluate(() => document.activeElement?.id)).toBe('main');

  await page.keyboard.press('Tab');
  expect(
    await page.evaluate(() => document.activeElement?.closest('main') !== null),
  ).toBe(true);

  const menuButton = page.getByRole('button', { name: 'Open menu' });
  await menuButton.click();
  const drawer = page.getByRole('dialog', { name: 'Menu' });
  await expect(drawer).toBeVisible();
  await capture(page, 'drawer-mobile.png');

  for (let index = 0; index < 8; index += 1) {
    await page.keyboard.press('Tab');
    expect(await page.evaluate(() => document.activeElement?.closest('[role="dialog"]') !== null)).toBe(
      true,
    );
  }

  await page.keyboard.press('Escape');
  await expect(drawer).toHaveCount(0);
  await expect(menuButton).toBeFocused();
});
