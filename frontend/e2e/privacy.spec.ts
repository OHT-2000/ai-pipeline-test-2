import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-013/native-attempt-0002',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

const profile = {
  id: 'e2e-user',
  email: 'ada@example.test',
  displayName: 'Ada User',
  phone: '+4915112345678',
  city: 'Berlin',
  contactSharingEnabled: false,
  roles: ['USER', 'SELLER'],
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  consents: [
    { type: 'TERMS', documentVersion: '1.0', grantedAt: '2026-01-01T10:00:00Z', revokedAt: null },
    { type: 'PRIVACY', documentVersion: '1.0', grantedAt: '2026-01-01T10:00:00Z', revokedAt: null },
    { type: 'MARKETING', documentVersion: '1.0', grantedAt: '2026-01-02T10:00:00Z', revokedAt: null },
  ],
};

const exportRequest = {
  requestId: 'export-1',
  type: 'EXPORT',
  status: 'COMPLETED',
  requestedAt: '2026-02-01T09:00:00Z',
  completedAt: '2026-02-01T09:00:01Z',
  cancelledAt: null,
  graceEndsAt: null,
  deferralReason: null,
  deferredUntil: null,
  downloadExpiresAt: '2026-02-02T09:00:00Z',
  downloadAvailable: true,
  downloadExpired: false,
};

const deferredErasure = {
  requestId: 'erasure-1',
  type: 'ERASURE',
  status: 'DEFERRED',
  requestedAt: '2026-02-01T09:00:00Z',
  completedAt: null,
  cancelledAt: null,
  graceEndsAt: '2026-03-03T09:00:00Z',
  deferralReason: 'PAID_ORDER',
  deferredUntil: '2026-05-02T09:00:00Z',
  downloadExpiresAt: null,
  downloadAvailable: false,
  downloadExpired: false,
};

const adminRequests = {
  content: [
    {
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

async function mockOverview(page: Page): Promise<void> {
  await page.route('**/api/v1/me', async (route) => {
    if (route.request().method() !== 'GET') {
      await route.fallback();
      return;
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(profile) });
  });
  await page.route('**/api/v1/me/privacy/requests', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify([exportRequest]),
    });
  });
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-user', displayName: 'Ada User', roles: ['USER', 'SELLER', 'ADMIN'] },
      accessToken: 'e2e-token',
    };
  });
});

for (const viewport of [
  { name: 'desktop', width: 1280, height: 800 },
  { name: 'mobile', width: 360, height: 800 },
]) {
  test(`privacy overview renders at ${viewport.name} without overflow or serious axe findings (AC-148)`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await mockOverview(page);
    await page.goto('/privacy');

    await expect(page.getByRole('heading', { name: 'Privacy', level: 1 })).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Consent history' })).toBeVisible();
    await expect(page.getByText(/Latest export: COMPLETED/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Request account deletion' })).toBeVisible();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, `privacy-${viewport.name}.png`), fullPage: true });
  });
}

test('erasure dialog requires acknowledgement, starts on Cancel and shows the pending state (AC-149)', async ({
  page,
}) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await mockOverview(page);
  await page.route('**/api/v1/me/privacy/erasure', async (route) => {
    await route.fulfill({
      status: 202,
      contentType: 'application/json',
      body: JSON.stringify({
        requestId: 'erasure-1',
        status: 'REQUESTED',
        graceEndsAt: '2026-03-03T09:00:00Z',
        deferralReason: null,
        deferredUntil: null,
      }),
    });
  });
  await page.goto('/privacy');

  await page.getByRole('button', { name: 'Request account deletion' }).click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeVisible();
  await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
  const confirm = dialog.getByRole('button', { name: 'Request deletion' });
  await expect(confirm).toBeDisabled();
  await dialog.getByRole('checkbox').check();
  await expect(confirm).toBeEnabled();
  await confirm.click();

  await expect(page.getByText('Account deletion pending')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Cancel deletion' })).toBeVisible();
  await page.screenshot({ path: path.join(screenshotDir, 'privacy-pending-desktop.png'), fullPage: true });
});

test('a pending account sees the deferred reason and cap (AC-148, AC-149)', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 });
  await page.addInitScript((privacy) => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: {
        id: 'e2e-user',
        displayName: 'Ada User',
        roles: ['USER', 'SELLER', 'ADMIN'],
        status: 'PENDING_DELETION',
      },
      accessToken: 'e2e-token',
      privacy,
    };
  }, {
    requestId: deferredErasure.requestId,
    status: deferredErasure.status,
    graceEndsAt: deferredErasure.graceEndsAt,
    deferralReason: deferredErasure.deferralReason,
    deferredUntil: deferredErasure.deferredUntil,
  });
  await page.goto('/privacy');

  await expect(page.getByText('Account deletion deferred')).toBeVisible();
  await expect(page.getByText(/you have a paid order in progress/)).toBeVisible();
  await expect(page.getByText(/The latest deferral ends/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Cancel deletion' })).toBeVisible();
  await expectNoHorizontalOverflow(page);
  await expectNoSeriousA11y(page);
  await page.screenshot({ path: path.join(screenshotDir, 'privacy-deferred-mobile.png'), fullPage: true });
});

test('admin sees request metadata only at desktop width (AC-195)', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.route('**/api/v1/admin/privacy/requests**', async (route) => {
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(adminRequests),
    });
  });
  await page.goto('/admin/privacy');

  await expect(page.getByRole('heading', { name: 'Privacy requests', level: 1 })).toBeVisible();
  await expect(page.getByRole('rowheader', { name: 'user-3' })).toBeVisible();
  await expect(page.getByText('ERASURE').first()).toBeVisible();
  await expect(page.getByText(/data\.json/i)).toHaveCount(0);
  await expectNoHorizontalOverflow(page);
  await expectNoSeriousA11y(page);
  await page.screenshot({ path: path.join(screenshotDir, 'admin-privacy-desktop.png'), fullPage: true });
});
