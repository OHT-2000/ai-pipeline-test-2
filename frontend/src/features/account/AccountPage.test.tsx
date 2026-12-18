import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: {
    id: 'user-1',
    email: 'seller@example.test',
    displayName: 'Test Seller',
    roles: ['USER', 'SELLER'],
  },
  accessToken: 'access-1',
};

const profile = {
  id: 'user-1',
  email: 'seller@example.test',
  displayName: 'Test Seller',
  phone: null,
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

describe('account page (AC-028, AC-206, AC-036)', () => {
  it('loads the owner profile and shows contact sharing as off by default', async () => {
    server.use(http.get('/api/v1/me', () => HttpResponse.json(profile)));
    renderApp(['/account'], { session });

    expect(await screen.findByLabelText(/Display name/)).toHaveValue('Test Seller');
    expect(screen.getByRole('heading', { level: 1, name: 'Account' })).toBeInTheDocument();
    expect(screen.getByText(/seller@example.test/)).toBeInTheDocument();
    expect(screen.getByRole('switch')).not.toBeChecked();
    expect(
      screen.getByText(
        'When this is on, your email and phone appear on your active listings. You can turn it off at any time.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByText('Sharing has never been enabled.')).toBeInTheDocument();
  });

  it('keeps the phone when sharing is enabled and then saves the profile', async () => {
    let body: unknown;
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.patch('/api/v1/me', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({
          ...profile,
          displayName: 'New Name',
          phone: '+491701234567',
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
        });
      }),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    const name = await screen.findByLabelText(/Display name/);
    await browser.clear(name);
    await browser.type(name, 'New Name');
    await browser.type(screen.getByLabelText(/Phone/), '+491701234567');
    await browser.click(screen.getByRole('switch'));
    await browser.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByText('Profile saved')).toBeInTheDocument();
    expect(body).toEqual({
      displayName: 'New Name',
      phone: '+491701234567',
      city: 'Berlin',
    });
    expect(screen.getByRole('switch')).toBeChecked();
    expect(screen.getByText(/Sharing has been on since/)).toBeInTheDocument();
  });

  it('keeps the account page and shows a focused summary when the current password is wrong', async () => {
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.put('/api/v1/me/password', () =>
        HttpResponse.json(
          {
            status: 401,
            code: 'MARKETPLACE_INVALID_CREDENTIALS',
            instance: 'corr-password',
            title: 'Invalid credentials',
            detail: 'Email or password is incorrect.',
          },
          { status: 401, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    await browser.type(await screen.findByLabelText(/Current password/), 'wrong-password');
    await browser.type(screen.getByLabelText(/^New password/), 'Correct-Horse-Battery-9!');
    await browser.type(screen.getByLabelText(/Confirm new password/), 'Correct-Horse-Battery-9!');
    await browser.click(screen.getByRole('button', { name: 'Change password' }));

    const summary = await screen.findByRole('alert');
    expect(summary).toHaveTextContent('Email or password is incorrect.');
    expect(screen.getByRole('heading', { level: 1, name: 'Account' })).toBeInTheDocument();
    expect(screen.getByLabelText(/Current password/)).toHaveValue('wrong-password');
  });

  it('keeps a saved phone visible while sharing is off', async () => {
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json({ ...profile, phone: null })),
      http.patch('/api/v1/me', () =>
        HttpResponse.json({ ...profile, phone: null, displayName: 'Renamed Seller' }),
      ),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    const phone = await screen.findByLabelText(/Phone/);
    await browser.type(phone, '+491701234567');
    await browser.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByText('Profile saved')).toBeInTheDocument();
    expect(phone).toHaveValue('+491701234567');
    expect(screen.getByText(/saved but hidden while contact sharing is off/)).toBeInTheDocument();
  });

  it('does not send a hidden phone field when sharing is off', async () => {
    let body: unknown;
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json({ ...profile, phone: null })),
      http.patch('/api/v1/me', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({ ...profile, phone: null, displayName: 'Renamed Seller' });
      }),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    const name = await screen.findByLabelText(/Display name/);
    await browser.clear(name);
    await browser.type(name, 'Renamed Seller');
    await browser.click(screen.getByRole('button', { name: 'Save profile' }));

    expect(await screen.findByText('Profile saved')).toBeInTheDocument();
    expect(body).toEqual({
      displayName: 'Renamed Seller',
      city: 'Berlin',
    });
  });

  it('shows a field error from the API and keeps the entered value', async () => {
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.patch('/api/v1/me', () =>
        HttpResponse.json(
          {
            status: 400,
            code: 'MARKETPLACE_VALIDATION_FAILED',
            instance: 'corr-profile',
            errors: [{ field: 'displayName', message: 'must be between 1 and 80 characters' }],
          },
          { status: 400, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    const name = await screen.findByLabelText(/Display name/);
    await browser.clear(name);
    await browser.type(name, 'Too long?');
    await browser.click(screen.getByRole('button', { name: 'Save profile' }));

    expect((await screen.findAllByText('must be between 1 and 80 characters')).length).toBeGreaterThan(0);
    expect(name).toHaveValue('Too long?');
  });

  it('changes the password and confirms every session was signed out', async () => {
    let body: unknown;
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.put('/api/v1/me/password', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    await browser.type(await screen.findByLabelText(/Current password/), 'Old-Password-9!');
    await browser.type(screen.getByLabelText(/^New password/), 'New-Correct-Horse-7!');
    await browser.type(screen.getByLabelText(/^Confirm new password/), 'New-Correct-Horse-7!');
    await browser.click(screen.getByRole('button', { name: 'Change password' }));

    expect(await screen.findByText('Password changed')).toBeInTheDocument();
    expect(body).toEqual({
      currentPassword: 'Old-Password-9!',
      newPassword: 'New-Correct-Horse-7!',
    });
  });

  it('cancels deletion, signs out and asks the user to sign in again', async () => {
    let cancelled = false;
    server.use(
      http.get('/api/v1/me', () =>
        HttpResponse.json(
          {
            status: 403,
            code: 'MARKETPLACE_ACCOUNT_PENDING_DELETION',
            instance: 'corr-pending',
            title: 'Account in erasure grace period',
            detail: 'Account is pending deletion',
          },
          { status: 403, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
      http.post('/api/v1/me/privacy/erasure/cancel', () => {
        cancelled = true;
        return HttpResponse.json({ status: 'ACTIVE' });
      }),
      http.post('/api/v1/auth/logout', () => new HttpResponse(null, { status: 204 })),
    );
    const app = renderApp(['/account'], { session });
    const browser = userEvent.setup();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Account scheduled for deletion' }),
    ).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Cancel deletion' }));

    await waitFor(() => expect(cancelled).toBe(true));
    expect(await screen.findByRole('heading', { level: 1, name: 'Log in' })).toBeInTheDocument();
    expect(await screen.findByText('Deletion cancelled')).toBeInTheDocument();
    expect(screen.getByText('Your account is active again. Sign in to continue.')).toBeInTheDocument();
    expect(app.getLocation().pathname).toBe('/login');
  });

  it('turns marketing emails on and off from the profile form', async () => {
    let body: unknown;
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.patch('/api/v1/me', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({
          ...profile,
          consents: [
            ...profile.consents,
            {
              type: 'MARKETING',
              documentVersion: '1.0',
              grantedAt: '2026-02-01T00:00:00Z',
              revokedAt: null,
            },
          ],
        });
      }),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    const marketing = await screen.findByLabelText(/Receive marketing emails/);
    expect(marketing).not.toBeChecked();
    await browser.click(marketing);

    expect(await screen.findByText('Marketing emails enabled')).toBeInTheDocument();
    expect(body).toEqual({ marketingOptIn: true });
    expect(marketing).toBeChecked();
  });

  it('saves a typed phone when contact sharing is enabled from the switch', async () => {
    let body: unknown;
    server.use(
      http.get('/api/v1/me', () => HttpResponse.json(profile)),
      http.patch('/api/v1/me', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json({
          ...profile,
          phone: '+491701234567',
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
        });
      }),
    );
    renderApp(['/account'], { session });
    const browser = userEvent.setup();

    await browser.type(await screen.findByLabelText(/Phone/), '+491701234567');
    await browser.click(screen.getByRole('switch'));

    expect(await screen.findByText('Contact sharing enabled')).toBeInTheDocument();
    expect(body).toEqual({ contactSharingEnabled: true, phone: '+491701234567' });
    expect(screen.getByLabelText(/Phone/)).toHaveValue('+491701234567');
  });

  it('shows when contact sharing was turned off', async () => {
    server.use(
      http.get('/api/v1/me', () =>
        HttpResponse.json({
          ...profile,
          consents: [
            ...profile.consents,
            {
              type: 'CONTACT_SHARING',
              documentVersion: '1.0',
              grantedAt: '2026-01-02T00:00:00Z',
              revokedAt: '2026-02-01T00:00:00Z',
            },
          ],
        }),
      ),
    );
    renderApp(['/account'], { session });

    await waitFor(() => expect(screen.getByText(/Sharing was turned off on/)).toBeInTheDocument());
  });
});
