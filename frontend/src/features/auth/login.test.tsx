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

describe('login (AC-024, AC-036)', () => {
  it('signs in, stores the session and follows a safe return path', async () => {
    let body: unknown;
    server.use(
      http.post('/api/v1/auth/login', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ user, accessToken: 'access-1', expiresInSeconds: 900 });
      }),
    );
    const app = renderApp(['/login?returnTo=%2Fcatalog']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    await waitFor(() => expect(app.getLocation().pathname).toBe('/catalog'));
    expect(body).toEqual({ email: 'seller@example.test', password: 'Correct-Horse-Battery-9!' });
    expect(screen.getByRole('button', { name: 'Account menu' })).toBeInTheDocument();
  });

  it('shows the same safe message for rejected credentials', async () => {
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Login rejected',
            status: 401,
            code: 'MARKETPLACE_INVALID_CREDENTIALS',
            instance: 'corr-login',
          },
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'unknown@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Wrong-Password-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Email or password is incorrect.');
    expect(alert.parentElement).toHaveFocus();
    expect(screen.getByLabelText(/Email/)).toHaveValue('unknown@example.test');
  });

  it('shows the generic message and correlation id for an unknown error code', async () => {
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json(
          {
            status: 500,
            code: 'MARKETPLACE_SOMETHING_NEW',
            instance: 'corr-unknown',
          },
          { status: 500, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Something went wrong. Try again.');
    expect(alert).toHaveTextContent('Correlation id: corr-unknown');
    expect(screen.getByLabelText(/Email/)).toHaveValue('seller@example.test');
  });

  it('shows a full-page state for a suspended account', async () => {
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json(
          { status: 403, code: 'MARKETPLACE_ACCOUNT_SUSPENDED', instance: 'corr-suspended' },
          { status: 403, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Account suspended' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Log in' })).not.toBeInTheDocument();
  });

  it('shows a full-page deletion state and cancels deletion for a pending account', async () => {
    let cancelled = false;
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json({
          user: { ...user, status: 'PENDING_DELETION' },
          accessToken: 'access-pending',
          expiresInSeconds: 900,
        }),
      ),
      http.post('/api/v1/me/privacy/erasure/cancel', () => {
        cancelled = true;
        return HttpResponse.json({ status: 'ACTIVE' });
      }),
      http.post('/api/v1/auth/logout', () => new HttpResponse(null, { status: 204 })),
      http.get('/api/v1/me', () =>
        HttpResponse.json({
          id: 'user-1',
          email: 'seller@example.test',
          displayName: 'Test Seller',
          phone: null,
          city: null,
          contactSharingEnabled: false,
          roles: ['USER', 'SELLER'],
          status: 'ACTIVE',
          createdAt: '2026-01-01T00:00:00Z',
          consents: [],
        }),
      ),
    );
    const app = renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Account scheduled for deletion' }),
    ).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Cancel deletion' }));

    await waitFor(() => expect(cancelled).toBe(true));
    await waitFor(() => expect(app.getLocation().pathname).toBe('/login'));
    expect(await screen.findByText('Deletion cancelled')).toBeInTheDocument();
    expect(screen.getByText('Your account is active again. Sign in to continue.')).toBeInTheDocument();
  });

  it('disables submit and shows the delay for a rate-limited login', async () => {
    server.use(
      http.post('/api/v1/auth/login', () =>
        HttpResponse.json(
          { status: 429, code: 'MARKETPLACE_RATE_LIMITED', instance: 'corr-rate' },
          {
            status: 429,
            headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '30' },
          },
        ),
      ),
    );
    renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.type(screen.getByLabelText(/Password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Try again in 30 seconds.');
    expect(screen.getByRole('button', { name: 'Log in' })).toBeDisabled();
    expect(screen.getByLabelText(/Email/)).toHaveValue('seller@example.test');
  });

  it('validates required fields before calling the API', async () => {
    let called = false;
    server.use(
      http.post('/api/v1/auth/login', () => {
        called = true;
        return HttpResponse.json({ user, accessToken: 'access-1' });
      }),
    );
    renderApp(['/login']);
    const browser = userEvent.setup();

    await browser.click(screen.getByRole('button', { name: 'Log in' }));

    expect((await screen.findAllByText('Enter your email address.')).length).toBeGreaterThan(0);
    expect(screen.getAllByText('Enter your password.').length).toBeGreaterThan(0);
    expect(called).toBe(false);
  });
});
