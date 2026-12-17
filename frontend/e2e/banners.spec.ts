import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-011/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];
const PNG = readFileSync(path.resolve(process.cwd(), 'e2e/fixtures/banner.png'));
const PREVIEW =
  'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nXQAAAAASUVORK5CYII=';

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const card = {
  id: 'listing-1',
  title: 'Vintage camera',
  primaryImageUrl: PREVIEW,
  saleMode: 'FIXED_PRICE',
  price: { amountMinor: 2500, currency: 'EUR' },
  currentHighBid: null,
  bidCount: 0,
  endsAt: null,
  timeRemainingSeconds: null,
  postedAt: '2026-03-10T12:00:00Z',
  rating: null,
  commentCount: 0,
  reserveMet: true,
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: null },
  category,
};

const detail = {
  ...card,
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [
    { id: 'image-1', mediaId: 'media-1', previewUrl: PREVIEW, primary: true, width: 800, height: 600 },
  ],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
};

const publicBanner = (id: string, slot: string, title: string, altText: string) => ({
  id,
  title,
  imageUrl: `/api/v1/media/${id}/content`,
  altText,
  targetUrl: 'https://example.test/sale',
  slot,
});

const adminBanner = {
  id: 'b1',
  title: 'Winter sale',
  mediaId: 'm1',
  imageUrl: '/api/v1/media/m1/content',
  altText: 'Winter sale up to 50%',
  targetUrl: 'https://example.test/sale',
  slot: 'HOME_HERO',
  active: true,
  priority: 10,
  maxClicks: 100,
  startsAt: '2026-12-01T00:00:00Z',
  endsAt: '2026-12-31T00:00:00Z',
  createdBy: 'e2e-user',
  createdAt: '2026-11-01T00:00:00Z',
  updatedAt: '2026-11-01T00:00:00Z',
  deletedAt: null as string | null,
  deleted: false,
  version: 1,
};

const statistics = [
  { date: '2026-03-10', impressions: 4, clicks: 2 },
  { date: '2026-03-11', impressions: 0, clicks: 0 },
  { date: '2026-03-12', impressions: 1, clicks: 0 },
];

function json(body: unknown, status = 200) {
  return { status, contentType: 'application/json', body: JSON.stringify(body) };
}

function problem(status: number, code: string, detailText = 'Error') {
  return {
    status,
    contentType: 'application/problem+json',
    body: JSON.stringify({ type: 'about:blank', title: 'Error', status, code, detail: detailText }),
  };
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

async function routePublic(page: Page, options: { empty?: boolean; capped?: boolean } = {}) {
  const state = { impressions: 0, clicks: 0 };
  await page.route('**/api/v1/banners**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    if (request.method() === 'GET' && url.pathname === '/api/v1/banners') {
      const slot = url.searchParams.get('slot');
      if (options.empty) {
        return route.fulfill(json([]));
      }
      const banners: Record<string, unknown[]> = {
        HOME_HERO: [publicBanner('b1', 'HOME_HERO', 'Winter sale', 'Winter sale up to 50%')],
        CATALOG_SIDE: [publicBanner('b2', 'CATALOG_SIDE', 'Catalog sale', 'Catalog promotion')],
        LISTING_DETAIL: [
          publicBanner('b3', 'LISTING_DETAIL', 'Detail sale', 'Listing detail promotion'),
        ],
      };
      return route.fulfill(json(banners[slot ?? ''] ?? []));
    }
    if (request.method() === 'POST' && url.pathname.endsWith('/impression')) {
      state.impressions += 1;
      return route.fulfill({ status: 204 });
    }
    if (request.method() === 'GET' && url.pathname.endsWith('/click')) {
      state.clicks += 1;
      if (options.capped) {
        return route.fulfill(problem(404, 'MARKETPLACE_NOT_FOUND', 'Click cap reached'));
      }
      return route.fulfill({ status: 302, headers: { Location: '/catalog' } });
    }
    return route.fulfill(problem(404, 'MARKETPLACE_NOT_FOUND'));
  });

  await page.route('**/api/v1/media**', (route) => {
    const url = new URL(route.request().url());
    if (
      route.request().method() === 'POST' &&
      (url.pathname === '/api/v1/media' || url.pathname === '/api/v1/media/uploads')
    ) {
      return route.fulfill(
        json(
          {
            mediaId: 'm1',
            status: 'READY',
            storagePath: 'banners/m1.png',
            width: 800,
            height: 600,
            contentType: 'image/png',
            byteSize: PNG.byteLength,
            contentUrl: '/api/v1/media/m1/content',
          },
          201,
        ),
      );
    }
    if (route.request().method() === 'GET' && url.pathname.startsWith('/api/v1/media/')) {
      return route.fulfill({ status: 200, contentType: 'image/png', body: PNG });
    }
    return route.fulfill(problem(404, 'MARKETPLACE_MEDIA_NOT_FOUND'));
  });

  await page.route('**/api/v1/categories', (route) => route.fulfill(json([category])));
  await page.route('**/api/v1/catalog/listings**', (route) => {
    const url = new URL(route.request().url());
    if (url.pathname === '/api/v1/catalog/listings/listing-1') {
      return route.fulfill(json(detail));
    }
    if (url.pathname.endsWith('/comments')) {
      return route.fulfill(
        json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      );
    }
    return route.fulfill(
      json({ content: [card], page: 0, size: 20, totalElements: 1, totalPages: 1 }),
    );
  });

  return state;
}

async function routeAdmin(page: Page, options: { conflict?: boolean; forbidden?: boolean } = {}) {
  let banners = [adminBanner];
  const state = { deletes: 0, puts: 0 };
  await page.route('**/api/v1/admin/banners**', async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    const method = request.method();
    if (options.forbidden) {
      return route.fulfill(problem(403, 'MARKETPLACE_FORBIDDEN'));
    }
    if (url.pathname === '/api/v1/admin/banners' && method === 'GET') {
      return route.fulfill(
        json({
          content: banners,
          page: 0,
          size: 20,
          totalElements: banners.length,
          totalPages: banners.length > 0 ? 1 : 0,
        }),
      );
    }
    if (url.pathname === '/api/v1/admin/banners' && method === 'POST') {
      const body = request.postDataJSON() as Record<string, unknown>;
      const created = {
        ...adminBanner,
        ...body,
        id: 'b2',
        imageUrl: '/api/v1/media/m1/content',
        createdBy: 'e2e-user',
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z',
        deletedAt: null as string | null,
        deleted: false,
        version: 1,
      };
      banners = [created, ...banners];
      return route.fulfill(json(created, 201));
    }
    if (url.pathname.endsWith('/stats') && method === 'GET') {
      return route.fulfill(json(statistics));
    }
    if (url.pathname === '/api/v1/admin/banners/b1' && method === 'PUT') {
      state.puts += 1;
      if (options.conflict) {
        return route.fulfill(problem(409, 'MARKETPLACE_VERSION_CONFLICT'));
      }
      const body = request.postDataJSON() as Record<string, unknown>;
      const updated = { ...adminBanner, ...body, version: 2 };
      banners = banners.map((banner) => (banner.id === 'b1' ? updated : banner));
      return route.fulfill(json(updated));
    }
    if (url.pathname.startsWith('/api/v1/admin/banners/') && method === 'DELETE') {
      state.deletes += 1;
      const id = url.pathname.split('/').pop();
      banners = banners.map((banner) =>
        banner.id === id
          ? { ...banner, active: false, deleted: true, deletedAt: '2026-12-01T00:00:00Z', version: 2 }
          : banner,
      );
      return route.fulfill({ status: 204 });
    }
    return route.fulfill(problem(404, 'MARKETPLACE_NOT_FOUND'));
  });
  await page.route('**/api/v1/media**', (route) => {
    const url = new URL(route.request().url());
    if (
      route.request().method() === 'POST' &&
      (url.pathname === '/api/v1/media' || url.pathname === '/api/v1/media/uploads')
    ) {
      return route.fulfill(
        json(
          {
            mediaId: 'm1',
            status: 'READY',
            storagePath: 'banners/m1.png',
            width: 800,
            height: 600,
            contentType: 'image/png',
            byteSize: PNG.byteLength,
            contentUrl: '/api/v1/media/m1/content',
          },
          201,
        ),
      );
    }
    if (route.request().method() === 'GET') {
      return route.fulfill({ status: 200, contentType: 'image/png', body: PNG });
    }
    return route.fulfill(problem(404, 'MARKETPLACE_MEDIA_NOT_FOUND'));
  });
  return state;
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-user', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
      accessToken: 'e2e-token',
    };
  });
});

test.describe('marketing banners (AC-126, AC-127)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} public slots render banners with impressions and no serious axe findings`, async ({
      page,
    }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      const state = await routePublic(page);
      let impressions = 0;
      page.on('request', (request) => {
        if (request.url().includes('/impression')) {
          impressions += 1;
        }
      });

      await page.goto('/');
      const homeLink = page.getByRole('link', { name: 'Winter sale up to 50%' });
      await expect(homeLink).toBeVisible();
      await expect(homeLink).toHaveAttribute('href', '/api/v1/banners/b1/click');
      await expect.poll(() => impressions).toBe(1);
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-home-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/catalog');
      await expect(page.getByRole('link', { name: 'Catalog promotion' })).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-catalog-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/listings/listing-1');
      await expect(page.getByRole('link', { name: 'Listing detail promotion' })).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-detail-${viewport.name}.png`),
        fullPage: true,
      });

      expect(state.impressions).toBeGreaterThanOrEqual(3);
    });

    test(`${viewport.name} empty slots render nothing`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await routePublic(page, { empty: true });

      await page.goto('/');
      await expect(page.getByRole('heading', { level: 1, name: 'Marketplace' })).toBeVisible();
      await expect(page.locator('[data-banner-slot]')).toHaveCount(0);
      await page.goto('/catalog');
      await expect(page.getByRole('heading', { level: 1, name: 'Catalog' })).toBeVisible();
      await expect(page.locator('[data-banner-slot]')).toHaveCount(0);
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
    });
  }

  test('click follows the tracked redirect and returns 404 after the cap', async ({ page }) => {
    await routePublic(page);
    await page.goto('/');
    const link = page.getByRole('link', { name: 'Winter sale up to 50%' });
    const redirect = page.waitForResponse((response) => response.url().includes('/b1/click'));
    await link.click();
    expect((await redirect).status()).toBe(302);
    await expect(page).toHaveURL(/\/catalog$/);

    await page.unroute('**/api/v1/banners**');
    await routePublic(page, { capped: true });
    await page.goto('/');
    const cappedLink = page.getByRole('link', { name: 'Winter sale up to 50%' });
    const capped = page.waitForResponse((response) => response.url().includes('/b1/click'));
    await cappedLink.click();
    expect((await capped).status()).toBe(404);
  });

  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} admin list, editor and statistics render without overflow`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await routeAdmin(page);

      await page.goto('/admin/banners');
      await expect(page.getByRole('heading', { level: 1, name: 'Banners' })).toBeVisible();
      await expect(page.getByText('Winter sale').filter({ visible: true }).first()).toBeVisible();
      if (viewport.name === 'mobile') {
        await expect(page.locator('main table')).toBeHidden();
      } else {
        await expect(page.getByRole('table', { name: 'Marketing banners' })).toBeVisible();
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-admin-list-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/admin/banners/b1/edit');
      await expect(page.getByRole('heading', { level: 1, name: 'Edit banner' })).toBeVisible();
      await expect(page.getByLabel(/Title/)).toHaveValue('Winter sale');
      await expect(page.getByLabel(/Alt text/)).toHaveValue('Winter sale up to 50%');
      await expect(page.getByLabel(/Target URL/)).toHaveValue('https://example.test/sale');
      await expect(page.getByRole('img', { name: 'Winter sale up to 50%' })).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-admin-editor-${viewport.name}.png`),
        fullPage: true,
      });

      await page.goto('/admin/banners/b1/stats');
      await expect(page.getByRole('heading', { level: 1, name: 'Banner statistics' })).toBeVisible();
      if (viewport.name === 'mobile') {
        await expect(page.getByText('Total').filter({ visible: true }).first()).toBeVisible();
      } else {
        await expect(page.getByRole('table', { name: 'Daily banner impressions and clicks' })).toBeVisible();
      }
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `banners-admin-stats-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('admin can create a banner with validation, preview and image upload', async ({ page }) => {
    await routeAdmin(page);
    await page.goto('/admin/banners');
    await expect(page.getByRole('heading', { level: 1, name: 'Banners' })).toBeVisible();
    await expect(page.getByText('Winter sale').filter({ visible: true }).first()).toBeVisible();

    await page.getByRole('link', { name: 'New banner' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'New banner' })).toBeVisible();

    await page.getByLabel(/Title/).fill('Spring sale');
    await page.getByLabel(/Alt text/).fill('Spring sale up to 30%');
    await page.getByLabel(/Target URL/).fill('http://insecure.test/sale');
    await page.locator('input[type=file]').setInputFiles({
      name: 'banner.png',
      mimeType: 'image/png',
      buffer: PNG,
    });
    await expect(page.getByText('banner.png')).toBeVisible();
    await expect(page.getByRole('img', { name: 'Spring sale up to 30%' })).toBeVisible();

    await page.getByRole('button', { name: 'Create banner' }).click();
    await expect(page.getByText('1 error needs your attention')).toBeVisible();
    await expect(page.getByText('Use an absolute https URL of at most 2048 characters.').first()).toBeVisible();
    await expect(page.getByLabel(/Title/)).toHaveValue('Spring sale');

    await page.getByLabel(/Target URL/).fill('https://example.test/sale');
    await page.getByRole('button', { name: 'Create banner' }).click();
    await expect(page).toHaveURL(/\/admin\/banners$/);
    await expect(page.getByText('Banner created')).toBeVisible();
    await expect(page.getByText('Spring sale').first()).toBeVisible();

    await page.getByRole('button', { name: 'Delete' }).first().click();
    await expect(page.getByRole('dialog')).toBeVisible();
    await page.getByRole('button', { name: 'Delete banner' }).click();
    await expect(page.getByText('Banner deleted')).toBeVisible();
    await expect(page.locator('main').getByText('Spring sale', { exact: true }).first()).toBeVisible();
    await expect(page.locator('main').getByText('Deleted', { exact: true }).filter({ visible: true }).first()).toBeVisible();

    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'banners-admin-list.png'),
      fullPage: true,
    });
  });

  test('admin sees statistics with zero-filled days', async ({ page }) => {
    await routeAdmin(page);
    await page.goto('/admin/banners');
    await page.getByRole('link', { name: 'Statistics' }).first().click();
    await expect(page.getByRole('heading', { level: 1, name: 'Banner statistics' })).toBeVisible();
    await expect(page.getByRole('table', { name: 'Daily banner impressions and clicks' })).toBeVisible();
    await expect(page.locator('main table tbody tr')).toHaveCount(3);
    await expect(page.getByRole('table', { name: 'Daily banner impressions and clicks' }).getByText('Total')).toBeVisible();
    await expectNoSeriousA11y(page);
  });

  test('unsaved changes are confirmed before leaving the editor', async ({ page }) => {
    await routeAdmin(page);
    await page.goto('/admin/banners/new');
    await page.getByLabel(/Title/).fill('Draft banner');

    await page.getByRole('link', { name: 'Back to banners' }).click();
    await expect(page.getByRole('dialog', { name: 'Discard unsaved changes?' })).toBeVisible();
    await page.getByRole('button', { name: 'Cancel' }).click();
    await expect(page.getByLabel(/Title/)).toHaveValue('Draft banner');

    await page.getByRole('link', { name: 'Back to banners' }).click();
    await page.getByRole('button', { name: 'Discard changes' }).click();
    await expect(page).toHaveURL(/\/admin\/banners$/);
  });

  test('version conflict preserves values and offers reload', async ({ page }) => {
    await routeAdmin(page, { conflict: true });
    await page.goto('/admin/banners/b1/edit');
    const title = page.getByLabel(/Title/);
    await expect(title).toHaveValue('Winter sale');
    await title.fill('My preserved title');
    await page.getByRole('button', { name: 'Save banner' }).click();
    await expect(page.getByText('This banner changed in another session')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Reload banner' })).toBeVisible();
    await expect(page.getByLabel(/Title/)).toHaveValue('My preserved title');

    await page.getByRole('button', { name: 'Reload banner' }).click();
    await expect(page.getByText('This banner changed in another session')).toHaveCount(0);
    await expect(page.getByLabel(/Title/)).toHaveValue('My preserved title');
  });

  test('forbidden admin access shows the no-access state', async ({ page }) => {
    await routeAdmin(page, { forbidden: true });
    await page.goto('/admin/banners');
    await expect(page.getByRole('heading', { level: 1, name: 'No access' })).toBeVisible();
    await expectNoSeriousA11y(page);
  });
});
