import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-009/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

async function stubSession(
  page: Page,
  session: { user: { id: string; displayName: string; roles: string[] }; accessToken: string },
): Promise<void> {
  await page.addInitScript((value) => {
    window.__MARKETPLACE_TEST_SESSION__ = value;
  }, session);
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

const buyerSession = {
  user: { id: 'buyer-1', displayName: 'Buyer One', roles: ['USER'] },
  accessToken: 'e2e-token',
};
const sellerSession = {
  user: { id: 'seller-1', displayName: 'Jane D.', roles: ['USER', 'SELLER'] },
  accessToken: 'e2e-token',
};
const strangerSession = {
  user: { id: 'stranger-1', displayName: 'Stranger', roles: ['USER'] },
  accessToken: 'e2e-token',
};

const thread = {
  id: 'thread-1',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  status: 'OPEN',
  lastActivityAt: '2026-12-15T13:00:00Z',
  createdAt: '2026-12-15T12:00:00Z',
  closedAt: null,
  viewerRole: 'buyer',
  canClose: false,
  buyer: { id: 'buyer-1', displayName: 'Buyer One', city: 'Berlin' },
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Hamburg' },
  messages: [
    {
      id: 'message-1',
      senderId: 'buyer-1',
      senderDisplayName: 'Buyer One',
      body: 'Is the lens included?',
      createdAt: '2026-12-15T12:30:00Z',
    },
    {
      id: 'message-2',
      senderId: 'seller-1',
      senderDisplayName: 'Jane D.',
      body: 'Yes, it is.',
      createdAt: '2026-12-15T13:00:00Z',
    },
  ],
};

const sellerThread = { ...thread, viewerRole: 'seller', canClose: true };
const closedThread = {
  ...sellerThread,
  status: 'CLOSED',
  canClose: false,
  closedAt: '2026-12-15T14:30:00Z',
};

const listPage = {
  content: [
    {
      id: 'thread-1',
      listingId: 'listing-1',
      listingTitle: 'Vintage camera',
      status: 'OPEN',
      lastActivityAt: '2026-12-15T13:00:00Z',
      createdAt: '2026-12-15T12:00:00Z',
      viewerRole: 'buyer',
      canClose: false,
      counterparty: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin' },
    },
  ],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

const catalogDetail = {
  id: 'listing-1',
  title: 'Vintage camera',
  primaryImageUrl: null,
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
  category: { id: 'cat-1', slug: 'electronics', name: 'Electronics' },
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
};

function problem(status: number, code: string) {
  return {
    status,
    contentType: 'application/problem+json',
    body: JSON.stringify({ status, code, detail: 'problem', errors: [], instance: 'corr-1' }),
  };
}

test.describe('inquiries (AC-107, AC-108, AC-164)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} inquiry list shows threads and last activity without overflow or serious axe findings`, async ({ page }) => {
      await stubSession(page, buyerSession);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.route('**/api/v1/inquiries?**', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(listPage) }),
      );
      await page.goto('/inquiries');

      await expect(page.getByRole('heading', { level: 1, name: 'Inquiries' })).toBeVisible();
      await expect(page.getByText('Vintage camera')).toBeVisible();
      await expect(page.getByText(/Seller: Jane D./)).toBeVisible();
      await expect(page.getByText(/Last activity/)).toBeVisible();
      await expect(page.getByText('Open', { exact: true })).toBeVisible();
      await expect(page.locator('body')).not.toContainText('@example.test');
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `inquiries-list-${viewport.name}.png`), fullPage: true });
    });
  }

  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} inquiry thread shows participants, chronology and composer without overflow or serious axe findings`, async ({ page }) => {
      await stubSession(page, buyerSession);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.route('**/api/v1/inquiries/thread-1', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(thread) }),
      );
      await page.goto('/inquiries/thread-1');

      await expect(page.getByRole('heading', { level: 1, name: 'Vintage camera' })).toBeVisible();
      const people = page.getByRole('region', { name: 'People' });
      await expect(people.getByText('Buyer One')).toBeVisible();
      await expect(people.getByText('Jane D.')).toBeVisible();
      await expect(page.getByText('Is the lens included?')).toBeVisible();
      await expect(page.getByText('Yes, it is.')).toBeVisible();
      await expect(page.getByLabel(/Write a message/)).toBeVisible();
      await expect(page.getByText('0 / 2000')).toBeVisible();
      await expect(page.getByRole('button', { name: 'Send' })).toBeDisabled();
      await expect(page.locator('body')).not.toContainText('@example.test');
      await expect(page.locator('body')).not.toContainText('+4915112345678');
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `inquiry-thread-${viewport.name}.png`), fullPage: true });
    });
  }

  test('a valid message is appended and announced politely', async ({ page }) => {
    await stubSession(page, buyerSession);
    await page.route('**/api/v1/inquiries/thread-1/messages', (route) =>
      route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          id: 'message-3',
          senderId: 'buyer-1',
          senderDisplayName: 'Buyer One',
          body: 'Can I collect it?',
          createdAt: '2026-12-15T14:00:00Z',
        }),
      }),
    );
    await page.route('**/api/v1/inquiries/thread-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(thread) }),
    );
    await page.goto('/inquiries/thread-1');

    const composer = page.getByLabel(/Write a message/);
    await composer.fill('Can I collect it?');
    await expect(page.getByText('17 / 2000')).toBeVisible();
    await page.getByRole('button', { name: 'Send' }).click();

    await expect(page.getByText('Can I collect it?')).toBeVisible();
    await expect(page.getByText('Message sent.')).toHaveAttribute('aria-live', 'polite');
    await expect(composer).toHaveValue('');
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'inquiry-message-sent-desktop.png'), fullPage: true });
  });

  test('an invalid message keeps the draft and focuses the alert', async ({ page }) => {
    await stubSession(page, buyerSession);
    await page.route('**/api/v1/inquiries/thread-1/messages', (route) =>
      route.fulfill(problem(400, 'MARKETPLACE_INVALID_MESSAGE')),
    );
    await page.route('**/api/v1/inquiries/thread-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(thread) }),
    );
    await page.goto('/inquiries/thread-1');

    const composer = page.getByLabel(/Write a message/);
    await composer.fill('<script>alert(1)</script>');
    await page.getByRole('button', { name: 'Send' }).click();

    await expect(page.getByText('Message not sent')).toBeVisible();
    await expect(
      page.getByText('Comments and messages must be plain text within the allowed length.'),
    ).toBeVisible();
    await expect(composer).toHaveValue('<script>alert(1)</script>');
    const focused = await page.evaluate(() => ({
      tabIndex: document.activeElement?.getAttribute('tabindex'),
      text: document.activeElement?.textContent ?? '',
    }));
    expect(focused.tabIndex).toBe('-1');
    expect(focused.text).toContain('Message not sent');
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'inquiry-message-invalid-desktop.png'), fullPage: true });
  });

  test('the seller closes the conversation and it becomes read-only', async ({ page }) => {
    await stubSession(page, sellerSession);
    await page.route('**/api/v1/inquiries/thread-1/close', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(closedThread),
      }),
    );
    await page.route('**/api/v1/inquiries/thread-1', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(sellerThread),
      }),
    );
    await page.goto('/inquiries/thread-1');

    await page.getByRole('button', { name: 'Close conversation' }).click();

    await expect(page.getByText('Conversation closed.')).toBeVisible();
    await expect(page.getByText('This conversation is closed. You can still read it.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Send' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Close conversation' })).toHaveCount(0);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'inquiry-thread-closed-desktop.png'), fullPage: true });
  });

  test('a non-participant direct link shows the not-found page', async ({ page }) => {
    await stubSession(page, strangerSession);
    await page.route('**/api/v1/inquiries/thread-1', (route) =>
      route.fulfill(problem(404, 'MARKETPLACE_NOT_FOUND')),
    );
    await page.goto('/inquiries/thread-1');

    await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
    await page.screenshot({ path: path.join(screenshotDir, 'inquiry-thread-not-found-desktop.png'), fullPage: true });
  });
});

test.describe('ask the seller entry (AC-106, AC-107)', () => {
  test('an anonymous visitor is prompted to sign in with returnTo', async ({ page }) => {
    await page.route('**/api/v1/catalog/listings/listing-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(catalogDetail) }),
    );
    await page.goto('/listings/listing-1');

    const link = page.getByRole('link', { name: 'Sign in to ask the seller' });
    await expect(link).toBeVisible();
    await expect(link).toHaveAttribute('href', '/login?returnTo=%2Flistings%2Flisting-1');
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'inquiry-ask-seller-anonymous-desktop.png'),
      fullPage: true,
    });
  });

  test('an authenticated buyer opens the thread from the listing', async ({ page }) => {
    await stubSession(page, buyerSession);
    await page.route('**/api/v1/catalog/listings/listing-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(catalogDetail) }),
    );
    await page.route('**/api/v1/inquiries', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(thread) }),
    );
    await page.route('**/api/v1/inquiries/thread-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(thread) }),
    );
    await page.goto('/listings/listing-1');

    await page.getByRole('button', { name: 'Ask the seller' }).click();

    await expect(page).toHaveURL(/\/inquiries\/thread-1$/);
    await expect(page.getByLabel(/Write a message/)).toBeVisible();
    await page.screenshot({
      path: path.join(screenshotDir, 'inquiry-ask-seller-desktop.png'),
      fullPage: true,
    });
  });

  test('the seller does not see an action to open their own listing', async ({ page }) => {
    await stubSession(page, sellerSession);
    await page.route('**/api/v1/catalog/listings/listing-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(catalogDetail) }),
    );
    await page.goto('/listings/listing-1');

    await expect(page.getByRole('heading', { name: 'Vintage camera' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Ask the seller' })).toHaveCount(0);
    await expect(page.getByRole('link', { name: 'Sign in to ask the seller' })).toHaveCount(0);
  });
});
