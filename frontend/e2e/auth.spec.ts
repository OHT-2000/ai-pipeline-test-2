import { test, expect, type Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { mkdirSync } from 'node:fs';
import path from 'node:path';

const attemptDir = path.resolve(
  process.cwd(),
  '..',
  process.env.PIPELINE_ATTEMPT_DIR ?? 'development/reports/FEAT-003/native-attempt-0001',
);
const screenshotDir = path.join(attemptDir, 'screenshots');
mkdirSync(screenshotDir, { recursive: true });

const SERIOUS = ['serious', 'critical'];

const profile = {
  id: 'e2e-user',
  email: 'seller@example.test',
  displayName: 'E2E Seller',
  phone: '+491701234567',
  city: 'Berlin',
  contactSharingEnabled: false,
  roles: ['USER', 'SELLER'],
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  consents: [
    {
      type: 'TERMS',
      documentVersion: '2026-01-01',
      grantedAt: '2026-01-01T00:00:00Z',
      revokedAt: null,
    },
    {
      type: 'PRIVACY',
      documentVersion: '2026-01-01',
      grantedAt: '2026-01-01T00:00:00Z',
      revokedAt: null,
    },
  ],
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

async function stubSession(page: Page, roles: string[]): Promise<void> {
  await page.addInitScript((sessionRoles) => {
    window.__MARKETPLACE_TEST_SESSION__ = {
      user: { id: 'e2e-user', displayName: 'E2E Seller', roles: sessionRoles },
      accessToken: 'e2e-token',
    };
  }, roles);
}

test.describe('auth forms at desktop and mobile widths (AC-036)', () => {
  const pages = [
    { path: '/login', heading: 'Log in', name: 'login' },
    { path: '/register', heading: 'Create an account', name: 'register' },
    { path: '/forgot-password', heading: 'Reset your password', name: 'forgot-password' },
    { path: '/reset-password?token=example', heading: 'Choose a new password', name: 'reset-password' },
  ];

  for (const viewport of [
    { name: 'desktop', width: 1280, height: 800 },
    { name: 'mobile', width: 360, height: 800 },
  ]) {
    test(`${viewport.name} auth forms have labels, no overflow and no serious axe findings`, async ({ page }) => {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      for (const form of pages) {
        await page.goto(form.path);
        await expect(page.getByRole('heading', { level: 1, name: form.heading })).toBeVisible();
        await expectNoHorizontalOverflow(page);
        await expectNoSeriousA11y(page);
        await page.screenshot({
          path: path.join(screenshotDir, `${form.name}-${viewport.name}.png`),
          fullPage: true,
        });
      }
    });
  }
});

test.describe('identity flows (AC-020, AC-024, AC-027, AC-036)', () => {
  test('login renders and signs in at desktop and mobile widths', async ({ page }) => {
    await page.route('**/api/v1/auth/login', async (route) => {
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify({
          user: { id: 'e2e-user', email: 'seller@example.test', displayName: 'E2E Seller', roles: ['USER', 'SELLER'] },
          accessToken: 'access-token',
          expiresInSeconds: 900,
        }),
      });
    });

    for (const viewport of [
      { name: 'desktop', width: 1280, height: 800 },
      { name: 'mobile', width: 360, height: 800 },
    ]) {
      await page.setViewportSize({ width: viewport.width, height: viewport.height });
      await page.goto('/login');
      await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();
      await page.getByLabel(/Email/).fill('seller@example.test');
      await page.getByLabel(/Password/).fill('Correct-Horse-Battery-9!');
      await expectNoHorizontalOverflow(page);
      await expectNoSeriousA11y(page);
      await page.screenshot({ path: path.join(screenshotDir, `login-${viewport.name}.png`), fullPage: true });
    }

    await page.getByRole('button', { name: 'Log in' }).click();
    await expect(page.getByRole('button', { name: 'Account menu' })).toBeVisible();
    await expect(page).toHaveURL(/\/$/);
  });

  test('registration collects mandatory consent and opens the account page', async ({ page }) => {
    await page.route('**/api/v1/auth/register', async (route) => {
      await route.fulfill({
        status: 201,
        contentType: 'application/json',
        body: JSON.stringify({
          user: { id: 'e2e-user', email: 'seller@example.test', displayName: 'E2E Seller', roles: ['USER', 'SELLER'] },
          accessToken: 'access-token',
        }),
      });
    });
    await page.route('**/api/v1/me', async (route) => {
      await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(profile) });
    });

    await page.goto('/register');
    await page.getByLabel(/Display name/).fill('E2E Seller');
    await page.getByLabel(/Email/).fill('seller@example.test');
    await page.getByLabel(/Password/).fill('Correct-Horse-Battery-9!');
    await page.getByLabel(/I accept the terms of use/).check();
    await page.getByLabel(/I have read the privacy notice/).check();
    await expectNoSeriousA11y(page);
    await page.getByRole('button', { name: 'Create account' }).click();

    await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
    await expect(page.getByText('seller@example.test')).toBeVisible();
    await page.screenshot({ path: path.join(screenshotDir, 'account-after-register.png'), fullPage: true });
  });

  test('the account page saves the contact-sharing switch and shows consent evidence', async ({ page }) => {
    let sharingBody: Record<string, unknown> = {};
    let profileBody: Record<string, unknown> = {};
    await stubSession(page, ['USER', 'SELLER']);
    await page.route('**/api/v1/me', async (route) => {
      if (route.request().method() === 'PATCH') {
        const body = (await route.request().postDataJSON()) as Record<string, unknown>;
        if ('contactSharingEnabled' in body) {
          sharingBody = body;
        } else {
          profileBody = body;
        }
        await route.fulfill({
          status: 200,
          contentType: 'application/json',
          body: JSON.stringify({
            ...profile,
            displayName: 'E2E Seller',
            contactSharingEnabled: true,
            consents: [
              ...profile.consents,
              {
                type: 'CONTACT_SHARING',
                documentVersion: '1.0',
                grantedAt: '2026-02-01T00:00:00Z',
                revokedAt: null,
              },
            ],
          }),
        });
      } else {
        await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(profile) });
      }
    });

    await page.goto('/account');
    await expect(page.getByRole('heading', { level: 1, name: 'Account' })).toBeVisible();
    const sharing = page.getByRole('switch', { name: /Share my contact details/ });
    await expect(sharing).not.toBeChecked();
    await sharing.check();
    await expect(page.getByText('Contact sharing enabled')).toBeVisible();
    expect(sharingBody).toEqual({ contactSharingEnabled: true });
    await expect(sharing).toBeChecked();
    await expect(page.getByText(/Sharing has been on since/)).toBeVisible();
    await page.getByRole('button', { name: 'Save profile' }).click();
    await expect(page.getByText('Profile saved')).toBeVisible();
    expect(profileBody).not.toHaveProperty('contactSharingEnabled');
    await page.screenshot({ path: path.join(screenshotDir, 'account-sharing.png'), fullPage: true });
    await page.setViewportSize({ width: 360, height: 800 });
    await expectNoHorizontalOverflow(page);
    await expectNoSeriousA11y(page);
    await page.screenshot({ path: path.join(screenshotDir, 'account-sharing-mobile.png'), fullPage: true });
  });

  test('forgot password always shows the same neutral confirmation', async ({ page }) => {
    await page.route('**/api/v1/auth/password-reset/request', async (route) => {
      await route.fulfill({
        status: 202,
        contentType: 'application/json',
        body: JSON.stringify({ message: 'If an account exists, a reset link has been sent.' }),
      });
    });

    await page.goto('/forgot-password');
    await page.getByLabel(/Email/).fill('unknown@example.test');
    await page.getByRole('button', { name: 'Send reset link' }).click();
    await expect(page.getByText(/If an account uses that email/)).toBeVisible();
    await expectNoSeriousA11y(page);
  });
});
