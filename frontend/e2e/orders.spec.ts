import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-008/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

async function stubSession(page: Page, roles: string[]): Promise<void> {
  await page.addInitScript((sessionRoles) => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'buyer-1', displayName: 'Buyer One', roles: sessionRoles },
      accessToken: 'e2e-token',
    };
  }, roles);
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

const order = {
  id: 'order-1',
  status: 'AWAITING_PAYMENT',
  origin: 'BUY_NOW',
  listingId: 'listing-1',
  listingTitle: 'Vintage camera',
  buyer: { id: 'buyer-1', displayName: 'Buyer One' },
  seller: { id: 'seller-1', displayName: 'Jane D.' },
  itemPrice: { amountMinor: 2500, currency: 'EUR' },
  fee: { amountMinor: 0, currency: 'EUR' },
  total: { amountMinor: 2500, currency: 'EUR' },
  paymentDueAt: '2026-12-17T12:00:00Z',
  paidAt: null,
  completedAt: null,
  createdAt: '2026-12-15T12:00:00Z',
  counterpartyContact: null,
  payment: null,
  canRate: false,
  rating: null,
};

const pageData = {
  content: [
    {
      id: order.id,
      status: order.status,
      origin: order.origin,
      listingId: order.listingId,
      listingTitle: order.listingTitle,
      itemPrice: order.itemPrice,
      fee: order.fee,
      total: order.total,
      paymentDueAt: order.paymentDueAt,
      createdAt: order.createdAt,
      counterparty: order.seller,
    },
  ],
  page: 0,
  size: 20,
  totalElements: 1,
  totalPages: 1,
};

const paidOrder = {
  ...order,
  status: 'PAID',
  paidAt: '2026-12-15T13:00:00Z',
  counterpartyContact: { email: 'jane@example.test', phone: '+491234567890' },
  payment: { provider: 'SIMULATED', status: 'CAPTURED', capturedAt: '2026-12-15T13:00:00Z' },
};

const completedOrder = {
  ...paidOrder,
  status: 'COMPLETED',
  completedAt: '2026-12-15T14:00:00Z',
  canRate: true,
};

test.beforeEach(async ({ page }) => {
  await stubSession(page, ['USER']);
});

test.describe('orders (AC-088, AC-099)', () => {
  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} order list shows status, total and payment due without overflow`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.route('**/api/v1/orders?**', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(pageData) }),
      );
      await page.goto('/orders');

      await expect(page.getByRole('heading', { level: 1, name: 'Orders' })).toBeVisible();
      await expect(page.getByText('Vintage camera')).toBeVisible();
      await expect(page.getByRole('article').getByText('Awaiting payment')).toBeVisible();
      await expect(page.getByText(/25,00/)).toBeVisible();
      await expect(page.getByText(/Payment due/)).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `orders-list-${viewport.name}.png`), fullPage: true });
    });
  }

  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} order detail shows breakdown, simulated label and actions without overflow`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.route('**/api/v1/orders/order-1', (route) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(paidOrder) }),
      );
      await page.goto('/orders/order-1');

      await expect(page.getByRole('heading', { level: 1, name: 'Vintage camera' })).toBeVisible();
      await expect(page.getByText('Item price')).toBeVisible();
      await expect(page.getByText('Fee')).toBeVisible();
      await expect(page.getByText('Simulated payment — no money moves.').first()).toBeVisible();
      await expect(page.getByRole('button', { name: 'Confirm receipt' })).toBeVisible();
      await expect(page.getByText('jane@example.test')).toBeVisible();
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `order-detail-${viewport.name}.png`), fullPage: true });
    });
  }

  test('payment confirmation reveals contact and announces success', async ({ page }) => {
    let paid = false;
    await page.route('**/api/v1/orders/order-1', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(paid ? paidOrder : order),
      }),
    );
    await page.route('**/api/v1/orders/order-1/payment', (route) => {
      paid = true;
      return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(paidOrder) });
    });

    await page.goto('/orders/order-1');
    await expect(page.getByText('Contact details become available after the order is paid.')).toBeVisible();
    await page.getByRole('button', { name: 'Pay now' }).click();
    await expect(page.getByRole('dialog')).toContainText('No money moves');
    await page.getByRole('dialog').getByRole('button', { name: 'Pay now' }).click();

    await expect(page.getByText('Payment captured. This order is now paid.')).toBeVisible();
    await expect(page.getByText('jane@example.test')).toBeVisible();
    await expect(page.getByText('Paid', { exact: true }).first()).toBeVisible();
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'order-paid-desktop.png'), fullPage: true });
  });

  test('payment-window failure shows safe copy and keeps the state', async ({ page }) => {
    await page.route('**/api/v1/orders/order-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(order) }),
    );
    await page.route('**/api/v1/orders/order-1/payment', (route) =>
      route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({
          status: 409,
          code: 'MARKETPLACE_PAYMENT_WINDOW_CLOSED',
          detail: 'closed',
          errors: [],
        }),
      }),
    );

    await page.goto('/orders/order-1');
    await page.getByRole('button', { name: 'Pay now' }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Pay now' }).click();
    await expect(page.getByText('The payment window has closed. The order can no longer be paid.')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Pay now' })).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Reload order' })).toBeVisible();
    await expect(page.getByText('Awaiting payment').first()).toBeVisible();
    await page.screenshot({ path: path.join(screenshotDir, 'order-payment-window-closed-desktop.png'), fullPage: true });
  });
});

test.describe('rating (AC-150, AC-152, AC-153)', () => {
  test('eligible buyer rates with keyboard-operable stars', async ({ page }) => {
    let rated = false;
    await page.route('**/api/v1/orders/order-1', (route) =>
      route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(rated ? { ...completedOrder, canRate: false, rating: { stars: 5, createdAt: '2026-12-15T15:00:00Z' } } : completedOrder),
      }),
    );
    await page.route('**/api/v1/orders/order-1/rating', (route) => {
      rated = true;
      return route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({ orderId: 'order-1', listingId: 'listing-1', stars: 5, createdAt: '2026-12-15T15:00:00Z' }),
      });
    });

    await page.goto('/orders/order-1');
    await expect(page.getByRole('heading', { name: 'Rate this purchase' })).toBeVisible();
    await page.getByRole('button', { name: '5 stars' }).focus();
    await page.keyboard.press('Enter');
    await page.getByRole('button', { name: 'Submit rating' }).click();

    await expect(page.getByText('Thanks — your rating was saved.')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'Rate this purchase' })).toHaveCount(0);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'order-rating-success-desktop.png'), fullPage: true });
  });

  test('rating form is usable at 360x800', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 800 });
    await page.route('**/api/v1/orders/order-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(completedOrder) }),
    );

    await page.goto('/orders/order-1');
    await expect(page.getByRole('heading', { name: 'Rate this purchase' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Submit rating' })).toBeDisabled();
    await page.getByRole('button', { name: '5 stars' }).click();
    await expect(page.getByRole('button', { name: 'Submit rating' })).toBeEnabled();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'order-rating-mobile.png'), fullPage: true });
  });

  test('duplicate rating shows the mapped safe message', async ({ page }) => {
    await page.route('**/api/v1/orders/order-1', (route) =>
      route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(completedOrder) }),
    );
    await page.route('**/api/v1/orders/order-1/rating', (route) =>
      route.fulfill({
        status: 409,
        contentType: 'application/problem+json',
        body: JSON.stringify({ status: 409, code: 'MARKETPLACE_DUPLICATE_RATING', detail: 'duplicate', errors: [] }),
      }),
    );

    await page.goto('/orders/order-1');
    await page.getByRole('button', { name: '4 stars' }).click();
    await page.getByRole('button', { name: 'Submit rating' }).click();
    await expect(page.getByText('You already rated this order.')).toBeVisible();
  });
});
