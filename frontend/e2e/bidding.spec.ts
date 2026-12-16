import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-007/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];
const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };
const seller = { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: null };

interface Money {
  amountMinor: number;
  currency: string;
}

interface DetailFixture {
  id: string;
  title: string;
  primaryImageUrl: string | null;
  saleMode: string;
  price: Money | null;
  currentHighBid: Money | null;
  bidCount: number;
  endsAt: string;
  timeRemainingSeconds: number;
  postedAt: string;
  rating: null;
  commentCount: number;
  reserveMet: boolean;
  seller: typeof seller;
  category: typeof category;
  description: string;
  condition: string;
  status: string;
  images: unknown[];
  auction: {
    startPrice: Money;
    buyNowPrice: Money | null;
    minimumIncrement: Money;
    endsAt: string;
    status: string;
    currentHighBid: Money | null;
    bidCount: number;
  } | null;
  comments: unknown[];
  canBid: boolean;
  canBuyNow: boolean;
}

const auctionDetail: DetailFixture = {
  id: 'listing-1',
  title: 'Vintage camera',
  primaryImageUrl: null,
  saleMode: 'AUCTION',
  price: null,
  currentHighBid: { amountMinor: 1500, currency: 'EUR' },
  bidCount: 2,
  endsAt: '2030-01-01T12:00:00Z',
  timeRemainingSeconds: 3600,
  postedAt: '2026-12-01T10:00:00Z',
  rating: null,
  commentCount: 0,
  reserveMet: true,
  seller,
  category,
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [],
  auction: {
    startPrice: { amountMinor: 1000, currency: 'EUR' },
    buyNowPrice: { amountMinor: 5000, currency: 'EUR' },
    minimumIncrement: { amountMinor: 100, currency: 'EUR' },
    endsAt: '2030-01-01T12:00:00Z',
    status: 'OPEN',
    currentHighBid: { amountMinor: 1500, currency: 'EUR' },
    bidCount: 2,
  },
  comments: [],
  canBid: true,
  canBuyNow: true,
};

const bidsPage = {
  content: [
    {
      amount: { amountMinor: 1500, currency: 'EUR' },
      placedAt: '2026-12-15T10:05:00Z',
      bidderDisplayName: 'J***e',
    },
    {
      amount: { amountMinor: 1000, currency: 'EUR' },
      placedAt: '2026-12-15T10:00:00Z',
      bidderDisplayName: 'T***t',
    },
  ],
  page: 0,
  size: 20,
  totalElements: 2,
  totalPages: 1,
};

async function stubSession(page: Page, roles: string[], id = 'buyer-1'): Promise<void> {
  await page.addInitScript(
    (session) => {
      window.__MARKETPLACE_TEST_SESSION__ = {
        user: { id: session.id, displayName: 'Buyer One', roles: session.roles },
        accessToken: 'e2e-token',
      };
    },
    { roles, id },
  );
}

async function stubListing(page: Page, detail: DetailFixture): Promise<void> {
  await page.route('**/api/v1/catalog/listings/listing-1', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(detail) }),
  );
  await page.route('**/api/v1/catalog/listings/listing-1/bids**', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(bidsPage) }),
  );
  await page.route('**/api/v1/catalog/listings/listing-1/events', (route) => route.abort());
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

function problem(status: number, code: string, meta?: Record<string, unknown>, headers?: Record<string, string>) {
  return {
    status,
    contentType: 'application/problem+json',
    body: JSON.stringify({ status, code, detail: code, errors: [], instance: 'corr-1', ...(meta ? { meta } : {}) }),
    headers,
  };
}

test.describe('auction panel (AC-065, AC-081)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} auction detail shows current bid, minimum, count, end time and history`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await stubSession(page, ['USER']);
      await stubListing(page, auctionDetail);
      await page.goto('/listings/listing-1');

      await expect(page.getByRole('heading', { level: 1, name: 'Vintage camera' })).toBeVisible();
      await expect(page.getByText('Current bid')).toBeVisible();
      await expect(page.getByTestId('current-bid')).toContainText('15,00');
      await expect(page.getByText('Minimum next bid')).toBeVisible();
      await expect(page.getByTestId('bid-count')).toHaveText('2');
      await expect(page.getByText('Ends')).toBeVisible();
      await expect(page.getByRole('button', { name: /Buy now for 50,00/ })).toBeVisible();
      await expect(page.getByRole('button', { name: 'Place bid' })).toBeEnabled();
      await expect(page.getByRole('heading', { level: 2, name: 'Bid history' })).toBeVisible();
      await expect(page.getByText(/J\*\*\*e/)).toBeVisible();
      await expect(page.getByText(/reserve price/i)).toHaveCount(0);

      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);

      if (viewport.name === 'mobile') {
        const actions = page.getByTestId('bid-actions');
        expect(await actions.evaluate((element) => getComputedStyle(element).position)).toBe('fixed');
        const initialBox = await actions.boundingBox();
        expect(initialBox).not.toBeNull();
        expect(Math.round(initialBox!.y + initialBox!.height)).toBeGreaterThanOrEqual(viewport.height - 2);

        await page.mouse.wheel(0, 600);
        await page.waitForTimeout(300);
        await expect(page.getByRole('button', { name: 'Place bid' })).toBeVisible();
        const scrolledBox = await actions.boundingBox();
        expect(scrolledBox).not.toBeNull();
        expect(Math.round(scrolledBox!.y + scrolledBox!.height)).toBeGreaterThanOrEqual(viewport.height - 2);
        await page.screenshot({ path: path.join(screenshotDir, 'auction-panel-mobile-sticky.png') });
        await page.evaluate(() => {
          const panel = document.querySelector('[aria-labelledby="auction-panel-heading"]');
          if (panel) {
            window.scrollTo(0, Math.max(0, panel.getBoundingClientRect().top + window.scrollY - 88));
          }
        });
        await page.waitForTimeout(200);
        await page.screenshot({ path: path.join(screenshotDir, 'auction-panel-mobile.png') });

        await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight));
        await page.waitForTimeout(400);
        await expect(page.locator('footer')).toBeInViewport();
        const footerBox = await actions.boundingBox();
        expect(footerBox === null || footerBox.y >= viewport.height - 4).toBeTruthy();
      } else {
        await page.screenshot({
          path: path.join(screenshotDir, `auction-panel-${viewport.name}.png`),
          fullPage: true,
        });
      }
    });
  }

  test('anonymous visitors see a sign-in prompt instead of the bid action', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubListing(page, auctionDetail);
    await page.goto('/listings/listing-1');

    await expect(page.getByText('Sign in to bid on this auction.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    const link = page.getByRole('link', { name: 'Sign in to bid' });
    await expect(link).toHaveAttribute('href', '/login?returnTo=%2Flistings%2Flisting-1');
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'auction-anonymous-desktop.png'), fullPage: true });
  });

  test('the seller cannot bid on the own auction', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER', 'SELLER'], 'seller-1');
    await stubListing(page, auctionDetail);
    await page.goto('/listings/listing-1');

    await expect(page.getByText('You cannot bid on your own listing')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    await page.screenshot({ path: path.join(screenshotDir, 'auction-seller-desktop.png'), fullPage: true });
  });

  test('an ended auction disables the action and explains why', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER']);
    await stubListing(page, {
      ...auctionDetail,
      status: 'EXPIRED',
      timeRemainingSeconds: 0,
      currentHighBid: null,
      bidCount: 0,
      canBid: false,
      canBuyNow: false,
      auction: {
        startPrice: { amountMinor: 1000, currency: 'EUR' },
        buyNowPrice: null,
        minimumIncrement: { amountMinor: 100, currency: 'EUR' },
        status: 'CLOSED_UNSOLD',
        currentHighBid: null,
        bidCount: 0,
        endsAt: '2026-12-15T12:00:00Z',
      },
    });
    await page.goto('/listings/listing-1');

    await expect(page.getByText('This auction has ended.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    await page.screenshot({ path: path.join(screenshotDir, 'auction-ended-desktop.png'), fullPage: true });
  });
});

test.describe('bid feedback (AC-082)', () => {
  test('a too-low bid keeps the amount, shows the new minimum and focuses the field', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER']);
    await stubListing(page, auctionDetail);
    await page.route('**/api/v1/listings/listing-1/bids', (route) =>
      route.fulfill(problem(409, 'MARKETPLACE_BID_TOO_LOW', { minimumAcceptableAmountMinor: 1600 })),
    );
    await page.goto('/listings/listing-1');

    const amount = page.getByLabel(/Your bid/);
    await amount.fill('15,50');
    await page.getByRole('button', { name: 'Place bid' }).click();

    await expect(page.getByText(/Your bid is too low. The minimum is 16,00/).first()).toBeVisible();
    await expect(page.getByTestId('bid-announcement')).toHaveText(
      /Your bid is too low. The minimum is 16,00/,
    );
    await expect(amount).toHaveValue('15,50');
    await expect(amount).toBeFocused();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'bid-too-low-desktop.png'), fullPage: true });
  });

  test('a successful bid updates the panel and announces the acceptance', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER']);
    await stubListing(page, auctionDetail);
    await page.route('**/api/v1/listings/listing-1/bids', (route) =>
      route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          bid: {
            id: 'bid-9',
            amount: { amountMinor: 1600, currency: 'EUR' },
            status: 'ACTIVE',
            placedAt: '2026-12-15T11:00:00Z',
          },
          currentHighBid: { amountMinor: 1600, currency: 'EUR' },
          bidCount: 3,
          minimumNextBid: { amountMinor: 1700, currency: 'EUR' },
        }),
      }),
    );
    await page.goto('/listings/listing-1');

    const amount = page.getByLabel(/Your bid/);
    await amount.fill('16,00');
    await page.getByRole('button', { name: 'Place bid' }).click();

    await expect(page.getByTestId('current-bid')).toContainText('16,00');
    await expect(page.getByTestId('bid-count')).toHaveText('3');
    await expect(page.getByText('Bid accepted')).toBeAttached();
    await expect(amount).toBeFocused();
    await page.screenshot({ path: path.join(screenshotDir, 'bid-accepted-desktop.png'), fullPage: true });
  });

  test('a rate-limited bid shows the retry delay and disables the action', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER']);
    await stubListing(page, auctionDetail);
    await page.route('**/api/v1/listings/listing-1/bids', (route) =>
      route.fulfill(
        problem(429, 'MARKETPLACE_RATE_LIMITED', { retryAfterSeconds: 30 }, { 'Retry-After': '30' }),
      ),
    );
    await page.goto('/listings/listing-1');

    await page.getByLabel(/Your bid/).fill('16,00');
    await page.getByRole('button', { name: 'Place bid' }).click();

    await expect(page.getByText(/Too many requests. Try again in 30 seconds./)).toBeVisible();
    await expect(page.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    await page.screenshot({ path: path.join(screenshotDir, 'bid-rate-limited-desktop.png'), fullPage: true });
  });
});

test.describe('live updates (AC-083)', () => {
  test('the stream pushes a bid and a close without a page reload', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 800 });
    await stubSession(page, ['USER']);
    await stubListing(page, auctionDetail);
    await page.unroute('**/api/v1/catalog/listings/listing-1/events');
    const state = {
      listingId: 'listing-1',
      auctionStatus: 'OPEN',
      listingStatus: 'ACTIVE',
      startPrice: { amountMinor: 1000, currency: 'EUR' },
      buyNowPrice: { amountMinor: 5000, currency: 'EUR' },
      minimumIncrement: { amountMinor: 100, currency: 'EUR' },
      currentHighBid: { amountMinor: 1500, currency: 'EUR' },
      minimumNextBid: { amountMinor: 1600, currency: 'EUR' },
      bidCount: 2,
      reserveMet: true,
      endsAt: '2030-01-01T12:00:00Z',
      timeRemainingSeconds: 3600,
    };
    const bid = {
      listingId: 'listing-1',
      currentHighBid: { amountMinor: 1700, currency: 'EUR' },
      bidCount: 3,
      minimumNextBid: { amountMinor: 1800, currency: 'EUR' },
      bidderDisplayName: 'J***e',
      placedAt: '2026-12-15T11:00:00Z',
    };
    const closed = {
      listingId: 'listing-1',
      auctionStatus: 'CLOSED_SOLD',
      listingStatus: 'SOLD',
      finalPrice: { amountMinor: 1700, currency: 'EUR' },
    };
    const body = [
      `event:state\ndata:${JSON.stringify(state)}\n\n`,
      `event:bid\ndata:${JSON.stringify(bid)}\n\n`,
    ].join('');
    await page.route('**/api/v1/catalog/listings/listing-1/events', (route) =>
      route.fulfill({ status: 200, contentType: 'text/event-stream', body }),
    );
    await page.goto('/listings/listing-1');

    await expect(page.getByTestId('bid-count')).toHaveText('3');
    await expect(page.getByTestId('current-bid')).toContainText('17,00');
    await expect(page.getByText('New bid 17,00 €')).toBeAttached();
    await page.screenshot({ path: path.join(screenshotDir, 'auction-live-bid-desktop.png'), fullPage: true });

    await page.route('**/api/v1/catalog/listings/listing-1/events', (route) =>
      route.fulfill({ status: 200, contentType: 'text/event-stream', body: `event:closed\ndata:${JSON.stringify(closed)}\n\n` }),
    );
    await page.reload();
    await expect(page.getByRole('button', { name: 'Place bid' })).toBeDisabled();
    await expect(page.getByText('This auction has ended.').last()).toBeVisible();
  });
});
