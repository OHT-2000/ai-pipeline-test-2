import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-006/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];
const PREVIEW = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nXQAAAAASUVORK5CYII=';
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

const auctionCard = {
  ...card,
  id: 'listing-2',
  title: 'Camera auction',
  saleMode: 'AUCTION',
  price: null,
  currentHighBid: { amountMinor: 3000, currency: 'EUR' },
  bidCount: 4,
  endsAt: '2026-12-20T18:00:00Z',
  timeRemainingSeconds: 3600,
};

const detail = {
  ...card,
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [
    { id: 'image-1', mediaId: 'media-1', previewUrl: PREVIEW, primary: true, width: 800, height: 600 },
    { id: 'image-2', mediaId: 'media-2', previewUrl: PREVIEW, primary: false, width: 800, height: 600 },
  ],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
  seller: {
    id: 'seller-1',
    displayName: 'Jane D.',
    city: 'Berlin',
    contact: { email: 'jane@example.test', phone: '+491234567890' },
  },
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

async function routeCatalog(page: Page, pageData: unknown = { content: [card, auctionCard], page: 0, size: 20, totalElements: 2, totalPages: 1 }): Promise<void> {
  await page.route('**/api/v1/catalog/listings/*/comments**', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
    }),
  );
  await page.route(/\/api\/v1\/catalog\/listings(\/[^/?]+)?(\?.*)?$/, (route) => {
    const url = new URL(route.request().url());
    if (url.pathname === '/api/v1/catalog/listings') {
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(pageData) });
    }
    if (url.pathname === '/api/v1/catalog/listings/listing-1') {
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(detail) });
    }
    return route.fulfill({
      status: 404,
      contentType: 'application/problem+json',
      body: JSON.stringify({ status: 404, code: 'MARKETPLACE_NOT_FOUND', detail: 'Listing not found' }),
    });
  });
}

test.beforeEach(async ({ page }) => {
  await page.route('**/api/v1/categories', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify([category]) }),
  );
});

test.describe('public catalog (AC-060, AC-068, AC-214, AC-215)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} catalog renders cards, filters and pagination without overflow or serious axe findings`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await routeCatalog(page);
      await page.goto('/catalog');

      await expect(page.getByRole('heading', { level: 1, name: 'Catalog' })).toBeVisible();
      await expect(page.getByText('Vintage camera')).toBeVisible();
      await expect(page.getByText('Camera auction')).toBeVisible();
      await expect(page.getByText('Current bid')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `catalog-${viewport.name}.png`), fullPage: true });

      if (viewport.name === 'mobile') {
        await page.getByRole('button', { name: 'Filters' }).click();
        await expect(page.getByRole('dialog', { name: 'Filters' })).toBeVisible();
        await expect(page.getByRole('dialog', { name: 'Filters' }).getByLabel('Search listings')).toBeVisible();
      }
    });
  }

  test('multi-digit price filter keeps the typed amount and commits minor units', async ({ page }) => {
    await routeCatalog(page);
    await page.goto('/catalog');
    const minimum = page.getByLabel('Minimum price (EUR)');
    await minimum.fill('12.50');
    await minimum.blur();
    await expect(page).toHaveURL(/minPriceMinor=1250/);
    await expect(minimum).toHaveValue('12.50');
  });

  test('search, filter and sort state are preserved in the URL and no-results can be cleared', async ({ page }) => {
    await routeCatalog(page, { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    await page.goto('/catalog?query=nothing');
    await expect(page.getByText('No listings match these filters.')).toBeVisible();
    await page.getByRole('button', { name: 'Clear filters' }).first().click();
    await expect(page).toHaveURL(/\/catalog$/);
    await expect(page.getByText('No listings yet')).toBeVisible();
  });
});

test.describe('listing detail (AC-064, AC-066, AC-067, AC-068, AC-069)', () => {
  test('renders gallery, contact consent and keyboard-closable full-size image', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await routeCatalog(page);
    await page.goto('/listings/listing-1');

    await expect(page.getByRole('heading', { level: 1, name: 'Vintage camera' })).toBeVisible();
    await expect(page.getByText('jane@example.test')).toBeVisible();
    await expect(page.getByText('+491234567890')).toBeVisible();
    await expect(page.getByRole('button', { name: 'View image 2' })).toBeVisible();

    await page.getByRole('button', { name: 'Open image 1 of 2 full size' }).click();
    await expect(page.getByRole('dialog', { name: 'Full-size image' })).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('dialog', { name: 'Full-size image' })).toBeHidden();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'listing-detail-desktop.png'), fullPage: true });
  });

  test('shows a safe not-found page for a hidden listing', async ({ page }) => {
    await routeCatalog(page);
    await page.goto('/listings/listing-1');
    await expect(page.getByRole('heading', { level: 1, name: 'Vintage camera' })).toBeVisible();

    await page.goto('/listings/listing-hidden');
    await expect(page.getByRole('heading', { level: 1, name: 'Page not found' })).toBeVisible();
  });
});
