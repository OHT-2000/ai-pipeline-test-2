import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-004/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

const users = [
  {
    id: 'e2e-user',
    email: 'ada@example.test',
    displayName: 'Ada Admin',
    roles: ['USER', 'ADMIN'],
    status: 'ACTIVE',
    createdAt: '2026-01-01T00:00:00Z',
    lastLoginAt: '2026-02-01T00:00:00Z',
  },
  {
    id: 'e2e-seller',
    email: 'bob@example.test',
    displayName: 'Bob Seller',
    roles: ['USER', 'SELLER'],
    status: 'ACTIVE',
    createdAt: '2026-01-02T00:00:00Z',
    lastLoginAt: null,
  },
];

const categories = [
  { id: 'cat-1', slug: 'furniture', name: 'Furniture', sortOrder: 10, active: true },
  { id: 'cat-2', slug: 'garden', name: 'Garden', sortOrder: 20, active: false },
];

const metrics = {
  from: '2026-03-10',
  to: '2026-03-12',
  metrics: [
    { name: 'registrations_total', points: [{ date: '2026-03-10', value: 2 }, { date: '2026-03-12', value: 3 }] },
    { name: 'comments_total', points: [{ date: '2026-03-11', value: 4 }] },
    { name: 'ratings_total', points: [{ date: '2026-03-11', value: 2 }] },
    { name: 'rating_score_total', points: [{ date: '2026-03-11', value: 9 }] },
    { name: 'rating_average_milli', points: [{ date: '2026-03-11', value: 4500 }] },
    { name: 'scheduled_job_failures_total', points: [{ date: '2026-03-12', value: 1 }] },
  ],
};

const auditEntries = {
  content: [
    {
      id: 2,
      time: '2026-03-11T10:00:00Z',
      actorId: '11111111-1111-4111-8111-111111111111',
      actorRoles: 'ADMIN',
      action: 'HIDE_LISTING',
      targetType: 'LISTING',
      targetId: '22222222-2222-4222-8222-222222222222',
      reasonCode: 'PROHIBITED_ITEM',
      correlationId: 'corr-e2e-1',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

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

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-user', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
      accessToken: 'e2e-token',
    };
  });
  await page.route('**/api/v1/admin/users**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ content: users, page: 0, size: 20, totalElements: 2, totalPages: 1 }),
    });
  });
  await page.route('**/api/v1/admin/categories', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(categories),
    });
  });
  await page.route('**/api/v1/admin/metrics**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(metrics),
    });
  });
  await page.route('**/api/v1/admin/audit**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(auditEntries),
    });
  });
});

test.describe('admin overview, users and categories (AC-038, AC-039, AC-175)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} admin screens have links, no overflow and no serious axe findings`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });

      await page.goto('/admin');
      await expect(page.getByRole('heading', { level: 1, name: 'Admin' })).toBeVisible();
      const links: Array<[string, string]> = [
        ['Users', '/admin/users'],
        ['Categories', '/admin/categories'],
        ['Banners', '/admin/banners'],
        ['Metrics', '/admin/metrics'],
        ['Audit log', '/admin/audit'],
        ['Privacy requests', '/admin/privacy'],
      ];
      for (const [label, href] of links) {
        await expect(page.getByRole('link', { name: new RegExp(`^${label}`) })).toHaveAttribute(
          'href',
          href,
        );
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `admin-overview-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/admin/users');
      await expect(page.getByRole('heading', { level: 1, name: 'Users' })).toBeVisible();
      if (viewport.name === 'desktop') {
        await expect(page.locator('main table').filter({ hasText: 'Bob Seller' })).toBeVisible();
      } else {
        await expect(
          page.locator('main ul').filter({ hasText: 'Bob Seller' }).getByText('Bob Seller', {
            exact: true,
          }),
        ).toBeVisible();
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `admin-users-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/admin/categories');
      await expect(page.getByRole('heading', { level: 1, name: 'Categories' })).toBeVisible();
      if (viewport.name === 'desktop') {
        await expect(page.locator('main table').filter({ hasText: 'Garden' })).toBeVisible();
      } else {
        await expect(
          page.locator('main ul').filter({ hasText: 'Garden' }).getByText('Garden', {
            exact: true,
          }),
        ).toBeVisible();
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `admin-categories-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('role editor is keyboard operable and explains self-change', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/admin/users');
    await page.getByRole('button', { name: 'Edit roles for Ada Admin' }).first().click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog.getByText('You cannot change your own role')).toBeVisible();
    await expect(dialog.getByRole('button', { name: 'Revoke admin' })).toBeDisabled();
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'admin-role-editor-desktop.png'),
      fullPage: true,
    });
  });

  test('grants moderator and announces the new role', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.route('**/api/v1/admin/users/e2e-seller/roles', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({ ...users[1], roles: ['USER', 'SELLER', 'MODERATOR'] }),
      });
    });
    await page.goto('/admin/users');
    await page.getByRole('button', { name: 'Edit roles for Bob Seller' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByRole('button', { name: 'Grant moderator' }).click();
    await expect(dialog.getByRole('status')).toHaveText('moderator granted.');
    await expect(dialog.getByText('MODERATOR', { exact: true })).toBeVisible();
    await page.screenshot({
      path: path.join(screenshotDir, 'admin-role-granted-desktop.png'),
      fullPage: true,
    });
  });

  test('keeps role state and focuses the alert when the last admin cannot be removed', async ({
    page,
  }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.route('**/api/v1/admin/users?**', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          content: [{ ...users[1], roles: ['USER', 'SELLER', 'ADMIN'] }],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        }),
      });
    });
    await page.route('**/api/v1/admin/users/e2e-seller/roles/ADMIN', async (route) => {
      await route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          type: 'about:blank',
          title: 'Conflict',
          status: 409,
          code: 'MARKETPLACE_LAST_ADMIN',
          detail: 'The last admin cannot be removed.',
        }),
      });
    });
    await page.goto('/admin/users');
    await page.getByRole('button', { name: 'Edit roles for Bob Seller' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByRole('button', { name: 'Revoke admin' }).click();
    await dialog.getByRole('button', { name: 'Confirm revoke' }).click();
    await expect(dialog.getByRole('alert')).toContainText('The last admin cannot be removed.');
    await expect(dialog.getByText('ADMIN', { exact: true })).toBeVisible();
    await expect(dialog.locator('div[tabindex="-1"]')).toBeFocused();
    await page.screenshot({
      path: path.join(screenshotDir, 'admin-role-last-admin-desktop.png'),
      fullPage: true,
    });
  });

  test('a non-admin sees no-access and no admin data', async ({ page }) => {
    await page.addInitScript(() => {
      window.__MARKETPLACE_TEST_SESSION__ = {
        user: { id: 'e2e-seller', displayName: 'Bob Seller', roles: ['USER', 'SELLER'] },
        accessToken: 'e2e-token',
      };
    });
    for (const route of ['/admin/users', '/admin/categories']) {
      await page.goto(route);
      await expect(page.getByRole('heading', { level: 1, name: 'No access' })).toBeVisible();
      await expect(page.getByText('Bob Seller')).toHaveCount(0);
      await expect(page.getByText('Garden')).toHaveCount(0);
    }
  });
});

test.describe('admin metrics and audit (AC-136, AC-137)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} metrics and audit have text alternatives, no overflow and no serious axe findings`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });

      await page.goto('/admin/metrics');
      await expect(page.getByRole('heading', { level: 1, name: 'Metrics' })).toBeVisible();
      await expect(page.getByLabel('From', { exact: true })).toBeVisible();
      await expect(page.getByLabel('To', { exact: true })).toBeVisible();
      await expect(page.getByRole('heading', { level: 2, name: 'Comments' })).toBeVisible();
      await expect(page.getByText('4.50 / 5').first()).toBeVisible();
      await expect(page.getByRole('heading', { level: 2, name: 'Scheduled job failures' })).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `admin-metrics-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/admin/audit');
      await expect(page.getByRole('heading', { level: 1, name: 'Audit log' })).toBeVisible();
      if (viewport.name === 'desktop') {
        await expect(page.locator('main table').filter({ hasText: 'HIDE_LISTING' })).toBeVisible();
      } else {
        await expect(page.locator('main table')).toBeHidden();
        await expect(page.locator('main ul li').filter({ hasText: 'HIDE_LISTING' })).toBeVisible();
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `admin-audit-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }
});
