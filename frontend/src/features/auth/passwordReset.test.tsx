import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';

describe('password reset (AC-027, AC-036)', () => {
  it('shows the same confirmation whether or not the account exists', async () => {
    let body: unknown;
    server.use(
      http.post('/api/v1/auth/password-reset/request', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(
          { message: 'If an account exists, a reset link has been sent.' },
          { status: 202 },
        );
      }),
    );
    renderApp(['/forgot-password']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/Email/), 'seller@example.test');
    await browser.click(screen.getByRole('button', { name: 'Send reset link' }));

    expect(await screen.findByText(/If an account uses that email/)).toBeInTheDocument();
    expect(body).toEqual({ email: 'seller@example.test' });
  });

  it('submits a matching new password with the token from the link', async () => {
    let body: unknown;
    server.use(
      http.post('/api/v1/auth/password-reset/confirm', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp(['/reset-password?token=reset-token']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/^New password/), 'New-Correct-Horse-7!');
    await browser.type(screen.getByLabelText(/^Confirm new password/), 'New-Correct-Horse-7!');
    await browser.click(screen.getByRole('button', { name: 'Save new password' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Password changed' })).toBeInTheDocument();
    expect(body).toEqual({ token: 'reset-token', newPassword: 'New-Correct-Horse-7!' });
  });

  it('rejects mismatched passwords before calling the API', async () => {
    let called = false;
    server.use(
      http.post('/api/v1/auth/password-reset/confirm', () => {
        called = true;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp(['/reset-password?token=reset-token']);
    const browser = userEvent.setup();

    await browser.type(screen.getByLabelText(/^New password/), 'New-Correct-Horse-7!');
    await browser.type(screen.getByLabelText(/^Confirm new password/), 'Different-Horse-8!');
    await browser.click(screen.getByRole('button', { name: 'Save new password' }));

    expect((await screen.findAllByText('The passwords do not match.')).length).toBeGreaterThan(0);
    expect(called).toBe(false);
  });

  it('warns when the link has no token', async () => {
    renderApp(['/reset-password']);
    expect(await screen.findByText(/Open the link from your reset email again/)).toBeInTheDocument();
  });
});
