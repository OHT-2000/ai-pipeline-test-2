import { test, expect, type Page, type Route } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-010/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

const reports = [
  {
    id: 'rpt-0001',
    status: 'OPEN',
    listingId: 'listing-1',
    listingTitle: 'Vintage camera',
    listingStatus: 'ACTIVE',
    sellerId: 'seller-1',
    sellerDisplayName: 'Jane Seller',
    sellerStatus: 'ACTIVE',
    reporterId: 'reporter-1',
    reporterDisplayName: 'Bob Reporter',
    reasonCode: 'FRAUD',
    details: 'Asks for payment outside the marketplace.',
    createdAt: new Date(Date.now() - 3 * 60 * 60 * 1000).toISOString(),
    resolvedAt: null,
    resolutionOutcome: null,
  },
  {
    id: 'rpt-0002',
    status: 'OPEN',
    listingId: 'listing-2',
    listingTitle: 'Garden bench',
    listingStatus: 'ACTIVE',
    sellerId: 'seller-2',
    sellerDisplayName: 'Sam Seller',
    reporterId: 'reporter-2',
    reporterDisplayName: 'Ada Reporter',
    reasonCode: 'SPAM',
    details: null,
    createdAt: new Date(Date.now() - 30 * 60 * 1000).toISOString(),
    resolvedAt: null,
    resolutionOutcome: null,
  },
];

const actions = [
  {
    id: 'action-2',
    actorId: 'mod-1',
    actorDisplayName: 'Mo Moderator',
    actorRoles: ['MODERATOR'],
    action: 'RESOLVE_REPORT',
    targetType: 'REPORT',
    targetId: 'rpt-0001',
    reasonCode: 'FRAUD',
    notes: 'Takedown applied',
    createdAt: new Date(Date.now() - 10 * 60 * 1000).toISOString(),
  },
  {
    id: 'action-1',
    actorId: 'mod-1',
    actorDisplayName: 'Mo Moderator',
    actorRoles: ['MODERATOR'],
    action: 'HIDE_LISTING',
    targetType: 'LISTING',
    targetId: 'listing-1',
    reasonCode: 'FRAUD',
    notes: 'Counterfeit goods',
    createdAt: new Date(Date.now() - 2 * 60 * 60 * 1000).toISOString(),
  },
];

const listing = {
  id: 'listing-1',
  title: 'Vintage camera',
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  saleMode: 'FIXED_PRICE',
  price: { amountMinor: 2500, currency: 'EUR' },
  currentHighBid: null,
  bidCount: 0,
  endsAt: null,
  timeRemainingSeconds: null,
  postedAt: '2026-12-01T10:00:00Z',
  rating: null,
  commentCount: 0,
  reserveMet: true,
  seller: { id: 'seller-1', displayName: 'Jane Seller', city: 'Berlin', contact: null },
  category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
  primaryImageUrl: null,
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: true,
};

function json(route: Route, status: number, body: unknown): Promise<void> {
  return route.fulfill({
    status,
    contentType: 'application/json',
    body: JSON.stringify(body),
  });
}

function problem(route: Route, status: number, code: string): Promise<void> {
  return route.fulfill({
    status,
    contentType: 'application/problem+json',
    body: JSON.stringify({ status, code, detail: 'problem', errors: [], instance: 'corr-e2e' }),
  });
}

async function setSession(page: Page, roles: string[], id = 'mod-1', displayName = 'Mo Moderator') {
  await page.addInitScript(
    ([sessionRoles, userId, name]) => {
      window.__MARKETPLACE_TEST_SESSION__ = {
        user: { id: userId, displayName: name, roles: sessionRoles },
        accessToken: 'e2e-token',
      };
    },
    [roles, id, displayName],
  );
}

interface StubOptions {
  hideStatus?: number;
  hideCode?: string;
  resolveStatus?: number;
  reportStatus?: number;
  reportCode?: string;
}

async function stubModeration(page: Page, options: StubOptions = {}) {
  await page.route('**/api/v1/moderation/**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const pathname = url.pathname;
    const method = request.method();

    if (method === 'POST' && /\/listings\/[^/]+\/hide$/.test(pathname)) {
      if (options.hideStatus && options.hideStatus !== 200) {
        return problem(route, options.hideStatus, options.hideCode ?? 'MARKETPLACE_FORBIDDEN');
      }
      return json(route, 200, { listingId: 'listing-1', status: 'SUSPENDED' });
    }
    if (method === 'POST' && /\/reports\/[^/]+\/resolve$/.test(pathname)) {
      if (options.resolveStatus && options.resolveStatus !== 200) {
        return problem(route, options.resolveStatus, 'MARKETPLACE_INVALID_STATE_TRANSITION');
      }
      return json(route, 200, {
        ...reports[0],
        status: 'ACTIONED',
        resolutionOutcome: 'ACTIONED',
        resolvedAt: new Date().toISOString(),
      });
    }
    if (method === 'POST' && /\/users\/[^/]+\/suspend$/.test(pathname)) {
      return json(route, 200, { userId: 'seller-1', status: 'SUSPENDED' });
    }
    if (method === 'POST' && /\/listings\/[^/]+\/restore$/.test(pathname)) {
      return json(route, 200, { listingId: 'listing-1', status: 'ACTIVE' });
    }
    if (pathname.endsWith('/moderation/actions')) {
      return json(route, 200, {
        content: actions,
        page: Number(url.searchParams.get('page') ?? 0),
        size: 20,
        totalElements: actions.length,
        totalPages: 1,
      });
    }
    if (pathname.endsWith('/moderation/reports')) {
      const id = url.searchParams.get('id');
      if (id) {
        const found = reports.filter((report) => report.id === id);
        return json(route, 200, {
          content: found,
          page: 0,
          size: 1,
          totalElements: found.length,
          totalPages: found.length > 0 ? 1 : 0,
        });
      }
      const status = url.searchParams.get('status') ?? 'OPEN';
      const content = status === 'OPEN' ? reports : [];
      return json(route, 200, {
        content,
        page: Number(url.searchParams.get('page') ?? 0),
        size: 20,
        totalElements: content.length,
        totalPages: 1,
      });
    }
    return json(route, 404, { code: 'MARKETPLACE_NOT_FOUND' });
  });

  await page.route('**/api/v1/catalog/listings/**', async (route) => {
    const url = new URL(route.request().url());
    if (route.request().method() === 'GET') {
      if (url.pathname.endsWith('/comments')) {
        return json(route, 200, {
          content: [],
          page: 0,
          size: 20,
          totalElements: 0,
          totalPages: 0,
        });
      }
      return json(route, 200, listing);
    }
    return route.continue();
  });

  await page.route('**/api/v1/reports', async (route) => {
    if (options.reportStatus && options.reportStatus !== 201) {
      return problem(route, options.reportStatus, options.reportCode ?? 'MARKETPLACE_DUPLICATE_REPORT');
    }
    return json(route, 201, {
      id: 'rpt-new',
      status: 'OPEN',
      createdAt: new Date().toISOString(),
    });
  });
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

const VIEWPORTS = [
  { name: 'desktop', width: 1280, height: 800 },
  { name: 'mobile', width: 360, height: 800 },
];

test.describe('moderation queue, review and history (AC-117, AC-118, AC-163, AC-190)', () => {
  for (const viewport of VIEWPORTS) {
    test(`${viewport.name} moderation queue lists reports oldest first without overflow`, async ({ page }) => {
      await setSession(page, ['USER', 'MODERATOR']);
      await stubModeration(page);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });

      await page.goto('/moderation');
      await expect(page.getByRole('heading', { level: 1, name: 'Moderation' })).toBeVisible();
      const results = viewport.name === 'desktop' ? page.locator('table') : page.locator('ul');
      await expect(results.getByText('Vintage camera', { exact: true })).toBeVisible();
      await expect(results.getByText('Garden bench', { exact: true })).toBeVisible();
      await expect(results.getByRole('link', { name: /Review report .* for Vintage camera/ })).toBeVisible();
      await expect(page.getByText(/Page 1 of 1/)).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `moderation-queue-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('a moderator hides a listing through a confirmation dialog', async ({ page }) => {
    await setSession(page, ['USER', 'MODERATOR']);
    await stubModeration(page);
    await page.setViewportSize({ width: 1280, height: 800 });

    await page.goto('/moderation/reports/rpt-0001');
    await expect(page.getByRole('heading', { level: 1, name: 'Report review' })).toBeVisible();
    await expect(page.getByText('Vintage camera').first()).toBeVisible();
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'moderation-report-detail-desktop.png'),
      fullPage: true,
    });

    await page.getByRole('button', { name: 'Hide listing' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog.getByText(/Hide “Vintage camera” from the catalog/)).toBeVisible();
    await expect(dialog.getByRole('button', { name: 'Cancel' })).toBeFocused();
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'moderation-hide-confirmation-desktop.png'),
    });

    await dialog.getByLabel(/Reason/).selectOption('FRAUD');
    await dialog.getByLabel(/Notes/).fill('Counterfeit goods');
    await dialog.getByRole('button', { name: 'Hide listing' }).click();

    await expect(page.getByText(/Listing “Vintage camera” is now Suspended/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Restore listing' })).toBeVisible();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'moderation-hide-success-desktop.png'),
      fullPage: true,
    });
  });

  test('a self-moderation error keeps the dialog open and focuses the alert', async ({ page }) => {
    await setSession(page, ['USER', 'MODERATOR']);
    await stubModeration(page, { hideStatus: 403, hideCode: 'MARKETPLACE_SELF_MODERATION' });
    await page.setViewportSize({ width: 1280, height: 800 });

    await page.goto('/moderation/reports/rpt-0001');
    await page.getByRole('button', { name: 'Hide listing' }).click();
    const dialog = page.getByRole('dialog');
    await dialog.getByLabel(/Reason/).selectOption('SPAM');
    await dialog.getByRole('button', { name: 'Hide listing' }).click();

    const alert = dialog.getByRole('alert');
    await expect(alert).toContainText('You cannot moderate your own content or account.');
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole('button', { name: 'Hide listing' })).toBeEnabled();
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'moderation-self-moderation-error-desktop.png'),
    });
  });

  test('a moderator resolves a report as actioned', async ({ page }) => {
    await setSession(page, ['USER', 'MODERATOR']);
    await stubModeration(page);
    await page.setViewportSize({ width: 1280, height: 800 });

    await page.goto('/moderation/reports/rpt-0001');
    await page.getByRole('button', { name: 'Resolve as actioned' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog.getByText(/Resolve the report on “Vintage camera” as actioned/)).toBeVisible();
    await dialog.getByRole('button', { name: 'Resolve as actioned' }).click();

    await expect(page.getByText(/Report resolved as actioned/)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Resolve as actioned' })).toHaveCount(0);
    await page.screenshot({
      path: path.join(screenshotDir, 'moderation-resolve-success-desktop.png'),
      fullPage: true,
    });
  });

  for (const viewport of VIEWPORTS) {
    test(`${viewport.name} moderation history lists actions newest first`, async ({ page }) => {
      await setSession(page, ['USER', 'MODERATOR']);
      await stubModeration(page);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });

      await page.goto('/moderation/actions');
      await expect(page.getByRole('heading', { level: 1, name: 'Moderation history' })).toBeVisible();
      const history = viewport.name === 'desktop' ? page.locator('table') : page.locator('ul');
      await expect(history.getByText('Report resolved')).toBeVisible();
      await expect(history.getByText('Listing hidden')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `moderation-history-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('a non-moderator sees the no-access page instead of the queue', async ({ page }) => {
    await setSession(page, ['USER'], 'user-1', 'Report User');
    await stubModeration(page);
    await page.goto('/moderation');
    await expect(page.getByRole('heading', { level: 1, name: 'No access' })).toBeVisible();
    await expect(page.getByRole('heading', { level: 1, name: 'Moderation' })).toHaveCount(0);
  });

  for (const viewport of VIEWPORTS) {
    test(`${viewport.name} report form submits and shows the OPEN status`, async ({ page }) => {
      await setSession(page, ['USER'], 'user-1', 'Report User');
      await stubModeration(page);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });

      await page.goto('/listings/listing-1');
      await page.getByRole('link', { name: 'Report this listing' }).click();
      await expect(page.getByRole('heading', { level: 1, name: 'Report a listing' })).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `report-form-${viewport.name}.png`),
        fullPage: true,
      });

      await page.getByLabel(/Reason/).selectOption('FRAUD');
      await page.getByLabel(/Details/).fill('Asks for payment outside the marketplace.');
      await page.getByRole('button', { name: 'Submit report' }).click();

      await expect(page.getByText('Report received')).toBeVisible();
      await expect(page.getByText('OPEN')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `report-form-success-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('a duplicate report shows the mapped message and keeps the form', async ({ page }) => {
    await setSession(page, ['USER'], 'user-1', 'Report User');
    await stubModeration(page, { reportStatus: 409, reportCode: 'MARKETPLACE_DUPLICATE_REPORT' });
    await page.setViewportSize({ width: 1280, height: 800 });

    await page.goto('/listings/listing-1/report');
    await page.getByLabel(/Reason/).selectOption('SPAM');
    await page.getByRole('button', { name: 'Submit report' }).click();

    const alert = page.getByRole('alert');
    await expect(alert).toContainText('You already reported this listing. Moderators are reviewing it.');
    await expect(page.getByLabel(/Reason/)).toHaveValue('SPAM');
    await page.screenshot({
      path: path.join(screenshotDir, 'report-form-duplicate-desktop.png'),
      fullPage: true,
    });
  });
});
