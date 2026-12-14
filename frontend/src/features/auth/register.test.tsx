import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';

const user = {
  id: 'user-1',
  email: 'seller@example.test',
  displayName: 'Test Seller',
  roles: ['USER', 'SELLER'],
  status: 'ACTIVE',
};

const profile = {
  ...user,
  phone: null,
  city: null,
  contactSharingEnabled: false,
  createdAt: '2026-01-01T00:00:00Z',
  consents: [],
};

async function fillRequiredFields(browser: ReturnType<typeof userEvent.setup>) {
  await browser.type(screen.getByLabelText(/Display name/), 'Test Seller');
  await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
  await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
}

describe('registration (AC-020, AC-021, AC-022, AC-036)', () => {
  it('requires both mandatory agreements before calling the API', async () => {
    let called = false;
    server.use(
      http.post('/api/v1/auth/register', () => {
        called = true;
        return HttpResponse.json({ user, accessToken: 'access-1' }, { status: 201 });
      }),
    );
    renderApp(['/register']);
    const browser = userEvent.setup();

    await fillRequiredFields(browser);
    await browser.click(screen.getByRole('button', { name: 'Create account' }));

    expect((await screen.findAllByText('Accept the terms of use to create an account.')).length).toBeGreaterThan(0);
    expect(screen.getAllByText('Accept the privacy notice to create an account.').length).toBeGreaterThan(0);
    expect(called).toBe(false);
  });

  it('marks the email field when the address is already registered', async () => {
    server.use(
      http.post('/api/v1/auth/register', () =>
        HttpResponse.json(
          {
            status: 409,
            code: 'MARKETPLACE_EMAIL_TAKEN',
            instance: 'corr-email',
            errors: [],
          },
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/register']);
    const browser = userEvent.setup();

    await fillRequiredFields(browser);
    await browser.click(screen.getByLabelText(/I accept the terms of use/));
    await browser.click(screen.getByLabelText(/I have read the privacy notice/));
    await browser.click(screen.getByRole('button', { name: 'Create account' }));

    expect((await screen.findAllByText('An account already uses this email. Sign in or use another email.')).length).toBeGreaterThan(0);
    expect(screen.getByLabelText(/Email/)).toHaveAttribute('aria-invalid', 'true');
  });

  it('registers with the accepted agreements and opens the account page', async () => {
    let body: Record<string, unknown> = {};
    server.use(
      http.post('/api/v1/auth/register', async ({ request }) => {
        body = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({ user, accessToken: 'access-1' }, { status: 201 });
      }),
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
    );
    const app = renderApp(['/register']);
    const browser = userEvent.setup();

    await fillRequiredFields(browser);
    await browser.click(screen.getByLabelText(/I accept the terms of use/));
    await browser.click(screen.getByLabelText(/I have read the privacy notice/));
    await browser.click(screen.getByRole('button', { name: 'Create account' }));

    await waitFor(() => expect(app.getLocation().pathname).toBe('/account'));
    expect(body).toMatchObject({
      email: 'seller@example.test',
      displayName: 'Test Seller',
      acceptedTerms: true,
      acceptedPrivacy: true,
      termsVersion: '2026-01-01',
      privacyVersion: '2026-01-01',
    });
    expect(await screen.findByRole('heading', { level: 1, name: 'Account' })).toBeInTheDocument();
  });

  it('shows a duplicate-email error without losing the form values', async () => {
    server.use(
      http.post('/api/v1/auth/register', () =>
        HttpResponse.json(
          {
            status: 409,
            code: 'MARKETPLACE_EMAIL_TAKEN',
            instance: 'corr-register',
          },
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/register']);
    const browser = userEvent.setup();

    await fillRequiredFields(browser);
    await browser.click(screen.getByLabelText(/I accept the terms of use/));
    await browser.click(screen.getByLabelText(/I have read the privacy notice/));
    await browser.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'An account already uses this email. Sign in or use another email.',
    );
    expect(screen.getByLabelText(/Email/)).toHaveValue('seller@example.test');
  });
});
