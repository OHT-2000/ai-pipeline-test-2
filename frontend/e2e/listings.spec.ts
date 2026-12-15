import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-005/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];
const PREVIEW = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nXQAAAAASUVORK5CYII=';

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const draft = {
  id: 'listing-1',
  status: 'DRAFT',
  version: 0,
  title: 'Vintage camera',
  description: 'A fully working vintage camera with a leather case.',
  category,
  condition: 'GOOD',
  saleMode: 'FIXED_PRICE',
  price: { amountMinor: 2500, currency: 'EUR' },
  auction: null,
  images: [],
  publishedAt: null,
  archivedAt: null,
  suspendedReasonCode: null,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
};

const workspace = [
  draft,
  { ...draft, id: 'listing-2', status: 'ACTIVE', version: 2, title: 'Desk lamp' },
  { ...draft, id: 'listing-3', status: 'ARCHIVED', version: 3, title: 'Old chair' },
  { ...draft, id: 'listing-4', status: 'SUSPENDED', version: 1, title: 'Hidden poster', suspendedReasonCode: 'MISLEADING' },
];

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

async function fillEditor(page: Page): Promise<void> {
  await page.getByLabel(/^Title/).fill('Vintage camera');
  await page.getByLabel(/^Description/).fill('A fully working vintage camera with a leather case.');
  await page.getByLabel(/^Category/).selectOption('cat-1');
  await page.getByLabel(/^Price/).fill('25.00');
}

test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-seller', displayName: 'Sam Seller', roles: ['USER', 'SELLER'] },
      accessToken: 'e2e-token',
    };
  });
  await page.route('**/api/v1/categories', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify([category]) }),
  );
});

test.describe('listing authoring and publication (AC-049, AC-050)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} workspace and editor render without overflow or serious axe findings`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.route('**/api/v1/listings/mine**', (route) =>
        route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({ content: workspace, page: 0, size: 20, totalElements: 4, totalPages: 1 }),
        }),
      );
      await page.goto('/sell');
      await expect(page.getByRole('heading', { level: 1, name: 'Seller workspace' })).toBeVisible();
      for (const tab of ['Draft', 'Active', 'Archived', 'Suspended']) {
        await expect(page.getByRole('button', { name: tab })).toBeVisible();
      }
      await expect(page.getByText('Hidden poster')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `seller-workspace-${viewport.name}.png`), fullPage: true });

      await page.route('**/api/v1/listings/listing-1/manage', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(draft) }),
      );
      await page.goto('/sell/listing-1/edit');
      await expect(page.getByRole('heading', { level: 1, name: 'Edit a listing' })).toBeVisible();
      await expect(page.getByLabel(/^Title/)).toHaveValue('Vintage camera');
      await expect(page.getByText('14/120')).toBeVisible();
      await expect(page.getByText('Save draft')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `listing-editor-${viewport.name}.png`), fullPage: true });
    });
  }

  test('publishing without an image shows a focused, linked summary and preserves values', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.route('**/api/v1/listings', async (route) => {
      if (route.request().method() === 'POST') {
        await route.fulfill({ status: 201, contentType: 'application/json', body: JSON.stringify(draft) });
      } else {
        await route.continue();
      }
    });
    await page.route('**/api/v1/listings/listing-1/publish', (route) =>
      route.fulfill({
        status: 422,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          status: 422,
          code: 'MARKETPLACE_LISTING_NOT_PUBLISHABLE',
          detail: 'The listing is not publishable',
          errors: [{ field: 'images', message: 'Add at least one image before publishing.' }],
          instance: 'corr-1',
        }),
      }),
    );
    await page.goto('/sell/new');
    await fillEditor(page);
    await page.getByRole('button', { name: 'Publish listing' }).click();
    await expect(page.getByText('Add at least one image before publishing.')).toBeVisible();
    await expect(page.getByLabel(/^Title/)).toHaveValue('Vintage camera');
    await expect(page.getByLabel(/^Price/)).toHaveValue('25.00');
    const summary = page.locator('div[tabindex="-1"]').filter({ hasText: 'Add at least one image before publishing.' });
    await expect(summary).toBeFocused();
    await page.screenshot({ path: path.join(screenshotDir, 'listing-publish-prerequisites-desktop.png'), fullPage: true });
  });

  test('a stale version shows a reload action and keeps entered values', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.route('**/api/v1/listings/listing-1/manage', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(draft) }),
    );
    await page.route('**/api/v1/listings/listing-1?version=*', (route) =>
      route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          status: 409,
          code: 'MARKETPLACE_VERSION_CONFLICT',
          detail: 'The listing was changed by another request',
          instance: 'corr-2',
        }),
      }),
    );
    await page.goto('/sell/listing-1/edit');
    await page.getByLabel(/^Title/).fill('Updated camera title');
    await page.getByRole('button', { name: 'Save draft' }).click();
    await expect(page.getByRole('button', { name: 'Reload listing' })).toBeVisible();
    await expect(page.getByLabel(/^Title/)).toHaveValue('Updated camera title');
    await page.screenshot({ path: path.join(screenshotDir, 'listing-version-conflict-desktop.png'), fullPage: true });
  });


  test('invalid price and auction window show linked, focused summaries', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/sell/new');
    await page.getByLabel(/^Title/).fill('Vintage camera');
    await page.getByLabel(/^Description/).fill('A fully working vintage camera with a leather case.');
    await page.getByLabel(/^Category/).selectOption('cat-1');
    await page.getByLabel(/^Price/).fill('0');
    await page.getByRole('button', { name: 'Publish listing' }).click();
    await expect(page.getByRole('link', { name: /Enter a price between/ })).toBeVisible();
    await expect(page.getByLabel(/^Title/)).toHaveValue('Vintage camera');
    const priceSummary = page.locator('div[tabindex="-1"]').filter({ hasText: 'Enter a price' });
    await expect(priceSummary).toBeFocused();
    await expect(page.locator('a[href="#listing-price"]')).toBeVisible();

    await page.getByLabel('Auction').check();
    await page.getByLabel(/^Start price/).fill('10.00');
    await page.getByLabel(/^Minimum increment/).fill('1.00');
    await page.getByLabel(/^Auction ends/).fill('2020-01-01T10:00');
    await page.getByRole('button', { name: 'Publish listing' }).click();
    await expect(page.getByRole('link', { name: /Choose an end time/ })).toBeVisible();
    const windowSummary = page.locator('div[tabindex="-1"]').filter({ hasText: 'Choose an end time' });
    await expect(windowSummary).toBeFocused();
    await page.screenshot({ path: path.join(screenshotDir, 'listing-invalid-price-window-desktop.png'), fullPage: true });
  });

  test('disables publish while the save request is in flight', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.route('**/api/v1/listings', async (route) => {
      if (route.request().method() === 'POST') {
        await new Promise((resolve) => setTimeout(resolve, 600));
        await route.fulfill({ status: 201, contentType: 'application/json', body: JSON.stringify(draft) });
      } else {
        await route.continue();
      }
    });
    await page.route('**/api/v1/listings/listing-1/publish', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ ...draft, status: 'ACTIVE', version: 1 }) }),
    );
    await page.route('**/api/v1/listings/mine**', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }) }),
    );
    await page.goto('/sell/new');
    await fillEditor(page);
    const publish = page.getByRole('button', { name: 'Publish listing' });
    await publish.click();
    await expect(publish).toBeDisabled();
    await expect(page.getByRole('heading', { level: 1, name: 'Seller workspace' })).toBeVisible();
  });

  test('multi-image uploader exposes reorder and primary selection', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    const twoImages = {
      ...draft,
      images: [
        { id: 'image-1', mediaId: 'media-1', previewUrl: PREVIEW, primary: true, width: 800, height: 600 },
        { id: 'image-2', mediaId: 'media-2', previewUrl: PREVIEW, primary: false, width: 800, height: 600 },
      ],
    };
    const secondPrimary = {
      ...twoImages,
      images: [
        { ...twoImages.images[0], primary: false },
        { ...twoImages.images[1], primary: true },
      ],
    };
    await page.route('**/api/v1/listings/listing-1/manage', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(twoImages) }),
    );
    await page.route('**/api/v1/listings/listing-1/images', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(secondPrimary) }),
    );
    await page.route('**/api/v1/listings/listing-1/images/image-2', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(twoImages) }),
    );
    await page.goto('/sell/listing-1/edit');
    await expect(page.getByRole('button', { name: 'Move image 2 up' })).toBeEnabled();
    await expectNoSeriousA11y(page);
    await page.getByRole('button', { name: 'Make primary - image 2' }).click();
    await expect(page.getByAltText('Listing image 2, primary')).toBeVisible();
    await expect(page.getByText('Primary image updated.')).toBeVisible();
    await page.getByRole('button', { name: 'Move image 2 up' }).click();
    await expect(page.getByText('Image order updated.')).toBeVisible();
    await page.screenshot({ path: path.join(screenshotDir, 'listing-multi-image-desktop.png'), fullPage: true });
  });

  test('uploads and attaches an image, then makes it primary', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    const withImage = {
      ...draft,
      images: [{ id: 'image-1', mediaId: 'media-1', previewUrl: PREVIEW, primary: true, width: 800, height: 600 }],
    };
    await page.route('**/api/v1/listings/listing-1/manage', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(draft) }),
    );
    await page.route('**/api/v1/media/uploads', (route) =>
      route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          mediaId: 'media-1',
          status: 'READY',
          storagePath: 'u/e2e-seller/media-1.png',
          width: 800,
          height: 600,
          contentType: 'image/png',
          byteSize: 1024,
          contentUrl: '/api/v1/media/media-1/content',
        }),
      }),
    );
    await page.route('**/api/v1/listings/listing-1/images', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(withImage) }),
    );
    await page.goto('/sell/listing-1/edit');
    await page.locator('#listing-image-file').setInputFiles({
      name: 'photo.png',
      mimeType: 'image/png',
      buffer: Buffer.from([0x89, 0x50, 0x4e, 0x47]),
    });
    await expect(page.getByAltText('Listing image 1, primary')).toBeVisible();
    await expect(page.getByText('Image uploaded and attached.')).toBeVisible();
    await page.screenshot({ path: path.join(screenshotDir, 'listing-image-upload-desktop.png'), fullPage: true });
  });
});
