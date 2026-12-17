import { test, expect, type Page, type Route } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-014/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

const category = { id: 'cat-1', slug: 'electronics', name: 'Electronics' };

const detail = {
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
  commentCount: 2,
  reserveMet: true,
  seller: { id: 'seller-1', displayName: 'Jane D.', city: 'Berlin', contact: null },
  category,
  description: 'A fully working vintage camera with a leather case.',
  condition: 'GOOD',
  status: 'ACTIVE',
  images: [],
  auction: null,
  comments: [],
  canBid: false,
  canBuyNow: false,
};

const report = {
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
  reasonCode: 'SPAM',
  details: 'Repeated spam posts.',
  createdAt: new Date(Date.now() - 3 * 60 * 60 * 1000).toISOString(),
  resolvedAt: null,
  resolutionOutcome: null,
};

interface CommentView {
  id: string;
  body: string;
  author: { displayName: string };
  createdAt: string;
  editedAt: string | null;
  version: number;
  canEdit: boolean;
  canDelete: boolean;
}

function comment(overrides: Partial<CommentView> = {}): CommentView {
  return {
    id: 'comment-1',
    body: 'Is this still available?',
    author: { displayName: 'Buyer One' },
    createdAt: new Date(Date.now() - 2 * 60 * 60 * 1000).toISOString(),
    editedAt: null,
    version: 0,
    canEdit: false,
    canDelete: false,
    ...overrides,
  };
}

function commentPage(comments: CommentView[], page = 0, size = 20) {
  return {
    content: comments.slice(page * size, page * size + size),
    page,
    size,
    totalElements: comments.length,
    totalPages: comments.length === 0 ? 0 : Math.ceil(comments.length / size),
  };
}

function json(route: Route, status: number, body: unknown): Promise<void> {
  return route.fulfill({ status, contentType: 'application/json', body: JSON.stringify(body) });
}

function problem(route: Route, status: number, code: string): Promise<void> {
  return route.fulfill({
    status,
    contentType: 'application/problem+json',
    body: JSON.stringify({ status, code, detail: 'problem', errors: [], instance: 'corr-e2e' }),
  });
}

function rateLimited(route: Route): Promise<void> {
  return route.fulfill({
    status: 429,
    contentType: 'application/problem+json',
    headers: { 'Retry-After': '60' },
    body: JSON.stringify({
      status: 429,
      code: 'MARKETPLACE_RATE_LIMITED',
      detail: 'Too many comments',
      errors: [],
      instance: 'corr-e2e',
    }),
  });
}

async function setSession(
  page: Page,
  roles: string[],
  id = 'buyer-1',
  displayName = 'Buyer One',
): Promise<void> {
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

interface CommentStubOptions {
  initial?: CommentView[];
  postStatus?: number;
  postCode?: string;
}

async function stubComments(page: Page, options: CommentStubOptions = {}) {
  let comments = [...(options.initial ?? [])];
  await page.route('**/api/v1/catalog/listings/**', (route) => {
    const url = new URL(route.request().url());
    if (url.pathname === '/api/v1/catalog/listings/listing-1') {
      return json(route, 200, detail);
    }
    if (url.pathname === '/api/v1/catalog/listings/listing-1/comments') {
      const pageNumber = Number(url.searchParams.get('page') ?? 0);
      const size = Number(url.searchParams.get('size') ?? 20);
      return json(route, 200, commentPage(comments, pageNumber, size));
    }
    return json(route, 200, commentPage([], 0, 20));
  });

  await page.route('**/api/v1/listings/listing-1/comments', async (route) => {
    if (options.postStatus && options.postStatus !== 201) {
      return options.postStatus === 429
        ? rateLimited(route)
        : problem(route, options.postStatus, options.postCode ?? 'MARKETPLACE_INVALID_MESSAGE');
    }
    const payload = (await route.request().postDataJSON()) as { body: string };
    const created = comment({
      id: `new-${comments.length + 1}`,
      body: payload.body,
      canEdit: true,
      canDelete: true,
    });
    comments = [created, ...comments];
    return json(route, 201, created);
  });

  await page.route('**/api/v1/comments/comment-1', async (route) => {
    if (route.request().method() === 'PATCH') {
      const payload = (await route.request().postDataJSON()) as { body: string; version: number };
      const updated = comment({
        ...comments[0],
        body: payload.body,
        version: payload.version + 1,
        editedAt: new Date().toISOString(),
        canEdit: true,
        canDelete: true,
      });
      comments = [updated];
      return json(route, 200, updated);
    }
    comments = comments.filter((entry) => entry.id !== 'comment-1');
    return route.fulfill({ status: 204, body: '' });
  });

  return {
    current: () => comments,
  };
}

async function stubModeration(page: Page) {
  let comments = [
    comment({ id: 'comment-1', body: 'Abusive comment', canDelete: true, canEdit: false }),
  ];
  let lastPayload: unknown = null;
  await page.route('**/api/v1/moderation/**', (route) => {
    const url = new URL(route.request().url());
    if (url.pathname === '/api/v1/moderation/reports') {
      return json(route, 200, {
        content: [report],
        page: 0,
        size: 1,
        totalElements: 1,
        totalPages: 1,
      });
    }
    if (
      route.request().method() === 'POST'
      && url.pathname === '/api/v1/moderation/comments/comment-1/delete'
    ) {
      lastPayload = route.request().postDataJSON();
      comments = [];
      return json(route, 200, {
        commentId: 'comment-1',
        deletedAt: new Date().toISOString(),
      });
    }
    return problem(route, 404, 'MARKETPLACE_NOT_FOUND');
  });

  await page.route('**/api/v1/catalog/listings/listing-1/comments**', (route) =>
    json(route, 200, commentPage(comments, 0, 100)),
  );

  return {
    lastPayload: () => lastPayload,
  };
}

test.beforeEach(async ({ page }) => {
  await page.route('**/api/v1/banners**', (route) => json(route, 200, []));
});

const VIEWPORTS = [
  { name: 'desktop', width: 1280, height: 800 },
  { name: 'mobile', width: 360, height: 800 },
];

test.describe('listing comments (AC-154, AC-155, AC-156, AC-159, AC-160, AC-196)', () => {
  for (const viewport of VIEWPORTS) {
    test(`${viewport.name} anonymous visitors read the public thread without overflow`, async ({ page }) => {
      await stubComments(page, {
        initial: [
          comment({ id: 'comment-1', body: 'Is this still available?' }),
          comment({
            id: 'comment-2',
            body: 'Can you ship it?',
            author: { displayName: 'Buyer Two' },
            editedAt: new Date().toISOString(),
            version: 1,
          }),
        ],
      });
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.goto('/listings/listing-1');

      const region = page.getByRole('region', { name: 'Comments (2)' });
      await expect(region).toBeVisible();
      await expect(region.getByText('Is this still available?')).toBeVisible();
      await expect(region.getByText('Can you ship it?')).toBeVisible();
      await expect(region.getByText('· edited')).toBeVisible();
      await expect(region.getByText('Sign in to comment')).toBeVisible();
      await expect(region.getByRole('button', { name: 'Post comment' })).toHaveCount(0);
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `comments-anonymous-${viewport.name}.png`),
        fullPage: true,
      });
    });

    test(`${viewport.name} an authenticated buyer posts a comment and hears the announcement`, async ({ page }) => {
      await setSession(page, ['USER']);
      await stubComments(page);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.goto('/listings/listing-1');

      await expect(page.getByRole('region', { name: 'Comments (0)' })).toBeVisible();
      await page.getByRole('textbox', { name: /^Comment/ }).fill('Is this still available?');
      await page.getByRole('button', { name: 'Post comment' }).click();

      await expect(page.getByText('Is this still available?', { exact: true })).toBeVisible();
      await expect(page.getByRole('region', { name: 'Comments (1)' })).toBeVisible();
      await expect(page.getByText('Comment posted.')).toHaveText('Comment posted.');
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `comments-posted-${viewport.name}.png`),
        fullPage: true,
      });
    });

    test(`${viewport.name} a moderator deletes a comment from report detail`, async ({ page }) => {
      await setSession(page, ['USER', 'MODERATOR'], 'mod-1', 'Mo Moderator');
      const state = await stubModeration(page);
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.goto('/moderation/reports/rpt-0001');

      await expect(page.getByRole('heading', { level: 1, name: 'Report review' })).toBeVisible();
      await expect(page.getByText('Abusive comment')).toBeVisible();
      await page.getByRole('button', { name: 'Delete' }).click();

      const dialog = page.getByRole('dialog');
      await expect(dialog).toBeVisible();
      await expect(dialog.getByRole('button', { name: 'Delete comment' })).toBeDisabled();
      await dialog.getByLabel(/Reason/).selectOption('OFFENSIVE');
      await dialog.getByLabel(/Notes/).fill('Insulting');
      await dialog.getByRole('button', { name: 'Delete comment' }).click();

      await expect(
        page.getByText('Comment deleted and recorded in moderation history.'),
      ).toBeVisible();
      await expect(page.getByText('Abusive comment')).toHaveCount(0);
      expect(state.lastPayload()).toEqual({ reasonCode: 'OFFENSIVE', notes: 'Insulting' });
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({
        path: path.join(screenshotDir, `comments-moderation-${viewport.name}.png`),
        fullPage: true,
      });
    });
  }

  test('desktop author edits then soft-deletes an own comment', async ({ page }) => {
    await setSession(page, ['USER']);
    await stubComments(page, {
      initial: [comment({ canEdit: true, canDelete: true })],
    });
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/listings/listing-1');

    await page.getByRole('button', { name: 'Edit' }).click();
    await page.getByRole('textbox', { name: /^Edit comment/ }).fill('Edited body');
    await page.getByRole('button', { name: 'Save comment' }).click();

    await expect(page.getByText('Edited body')).toBeVisible();
    await expect(page.getByText('· edited')).toBeVisible();
    await expect(page.getByText('Comment updated.')).toHaveText('Comment updated.');

    await page.getByRole('button', { name: 'Delete' }).click();
    await expect(page.getByText('No comments yet')).toBeVisible();
    await expect(page.getByText('Comment deleted.')).toHaveText('Comment deleted.');
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'comments-edit-delete-desktop.png'),
      fullPage: true,
    });
  });

  test('desktop a moderator cancels the delete dialog with the keyboard', async ({ page }) => {
    await setSession(page, ['USER', 'MODERATOR'], 'mod-1', 'Mo Moderator');
    const state = await stubModeration(page);
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/moderation/reports/rpt-0001');

    await page.getByRole('button', { name: 'Delete' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await page.keyboard.press('Escape');

    await expect(dialog).toHaveCount(0);
    await expect(page.getByText('Abusive comment')).toBeVisible();
    expect(state.lastPayload()).toBeNull();
  });

  test('mobile a moderator cancels the delete dialog with the keyboard', async ({ page }) => {
    await setSession(page, ['USER', 'MODERATOR'], 'mod-1', 'Mo Moderator');
    const state = await stubModeration(page);
    await page.setViewportSize({ width: 360, height: 800 });
    await page.goto('/moderation/reports/rpt-0001');

    await page.getByRole('button', { name: 'Delete' }).click();
    const dialog = page.getByRole('dialog');
    await expect(dialog).toBeVisible();
    await page.keyboard.press('Escape');

    await expect(dialog).toHaveCount(0);
    await expect(page.getByText('Abusive comment')).toBeVisible();
    expect(state.lastPayload()).toBeNull();
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
  });

  test('desktop rate limit keeps the draft and explains the wait', async ({ page }) => {
    await setSession(page, ['USER']);
    await stubComments(page, { postStatus: 429, postCode: 'MARKETPLACE_RATE_LIMITED' });
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.goto('/listings/listing-1');

    const textbox = page.getByRole('textbox', { name: /^Comment/ });
    await textbox.fill('Spam');
    await page.getByRole('button', { name: 'Post comment' }).click();

    await expect(page.getByText('Too many comments. Try again in 60 seconds.')).toBeVisible();
    await expect(textbox).toHaveValue('Spam');
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({
      path: path.join(screenshotDir, 'comments-rate-limit-desktop.png'),
      fullPage: true,
    });
  });
});
