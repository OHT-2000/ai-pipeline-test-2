import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { expectNoSeriousViolations } from '../../test/axe';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: {
    id: 'user-1',
    email: 'user@example.test',
    displayName: 'Uma User',
    roles: ['USER', 'SELLER'],
    status: 'ACTIVE',
  },
  accessToken: 'access-user',
};

const profile = {
  id: 'user-1',
  email: 'user@example.test',
  displayName: 'Uma User',
  phone: '+4915112345678',
  city: 'Berlin',
  contactSharingEnabled: false,
  roles: ['USER', 'SELLER'],
  status: 'ACTIVE',
  createdAt: '2026-01-01T00:00:00Z',
  consents: [
    { type: 'TERMS', documentVersion: '2026-01-01', grantedAt: '2026-01-01T10:00:00Z', revokedAt: null },
    { type: 'PRIVACY', documentVersion: '2026-01-01', grantedAt: '2026-01-01T10:00:00Z', revokedAt: null },
    {
      type: 'CONTACT_SHARING',
      documentVersion: '1.0',
      grantedAt: '2026-01-02T10:00:00Z',
      revokedAt: '2026-01-03T10:00:00Z',
    },
  ],
};

function exportRequest(overrides: Record<string, unknown> = {}) {
  return {
    requestId: 'export-1',
    type: 'EXPORT',
    status: 'COMPLETED',
    requestedAt: '2026-02-01T09:00:00Z',
    completedAt: '2026-02-01T09:00:01Z',
    cancelledAt: null,
    graceEndsAt: null,
    deferralReason: null,
    deferredUntil: null,
    downloadExpiresAt: '2026-02-02T09:00:00Z',
    downloadAvailable: true,
    downloadExpired: false,
    ...overrides,
  };
}

function erasureRequest(overrides: Record<string, unknown> = {}) {
  return {
    requestId: 'erasure-1',
    type: 'ERASURE',
    status: 'CANCELLED',
    requestedAt: '2026-02-01T09:00:00Z',
    completedAt: null,
    cancelledAt: '2026-02-02T09:00:00Z',
    graceEndsAt: '2026-03-03T09:00:00Z',
    deferralReason: null,
    deferredUntil: null,
    downloadExpiresAt: null,
    downloadAvailable: false,
    downloadExpired: false,
    ...overrides,
  };
}

function problem(status: number, code: string, detail: string) {
  return HttpResponse.json(
    { status, code, detail, instance: 'corr-1' },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

function handlers(requests: unknown[] = []) {
  return [
    http.get('/api/v1/me', () => HttpResponse.json(profile)),
    http.get('/api/v1/me/privacy/requests', () => HttpResponse.json(requests)),
  ];
}

describe('privacy overview (AC-148, AC-149)', () => {
  it('renders consent history, export status and the danger zone without serious axe violations', async () => {
    server.use(...handlers([exportRequest()]));
    const { container } = renderApp(['/privacy'], { session });

    expect(await screen.findByRole('heading', { name: 'Privacy', level: 1 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Consent history' })).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Consent history' })).toBeInTheDocument();
    expect(screen.getAllByText('CONTACT_SHARING').length).toBeGreaterThan(0);
    expect(screen.getByLabelText('Consent history cards')).toBeInTheDocument();
    expect(screen.getByText(/Latest export: COMPLETED/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Download export' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Delete your account' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Request account deletion' })).toBeInTheDocument();

    await expectNoSeriousViolations(container);
  });

  it('allows a new deletion request after a cancelled one', async () => {
    server.use(...handlers([erasureRequest()]));
    renderApp(['/privacy'], { session });
    const browser = userEvent.setup();

    expect(await screen.findByText('Latest deletion request: CANCELLED.')).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Request account deletion' }));

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
  });

  it('requires explicit acknowledgement, focuses Cancel and announces the new erasure status', async () => {
    server.use(
      ...handlers([]),
      http.post('/api/v1/me/privacy/erasure', () =>
        HttpResponse.json(
          { requestId: 'erasure-1', status: 'REQUESTED', graceEndsAt: '2026-03-03T09:00:00Z' },
          { status: 202 },
        ),
      ),
    );
    const { container } = renderApp(['/privacy'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Request account deletion' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getAllByText(/30-day grace period/i).length).toBeGreaterThan(0);
    expect(within(dialog).getByText(/personal data is anonymized/i)).toBeInTheDocument();
    const cancel = within(dialog).getByRole('button', { name: 'Cancel' });
    await waitFor(() => expect(cancel).toHaveFocus());
    const confirm = within(dialog).getByRole('button', { name: 'Request deletion' });
    expect(confirm).toBeDisabled();

    await browser.click(within(dialog).getByRole('checkbox'));
    expect(confirm).toBeEnabled();
    await browser.click(confirm);

    expect(await screen.findByText('Account deletion pending')).toBeInTheDocument();
    expect(
      screen.getAllByText(/Account deletion requested\. Your account is in a 30-day grace period/).length,
    ).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Cancel deletion' })).toBeInTheDocument();
    await expectNoSeriousViolations(container);
  });

  it('loads and renders a deferred erasure with its reason and cap for a pending account', async () => {
    const pending = {
      ...session,
      user: { ...session.user, status: 'PENDING_DELETION' },
      privacy: {
        requestId: 'erasure-1',
        status: 'DEFERRED',
        graceEndsAt: '2026-03-03T09:00:00Z',
        deferralReason: 'PAID_ORDER',
        deferredUntil: '2026-05-02T09:00:00Z',
      },
    };
    const { container } = renderApp(['/privacy'], { session: pending });

    expect(await screen.findByText('Account deletion deferred')).toBeInTheDocument();
    expect(
      screen.getByText(/Anonymization is deferred because you have a paid order in progress/),
    ).toBeInTheDocument();
    expect(screen.getByText(/The latest deferral ends/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Cancel deletion' })).toBeInTheDocument();
    await expectNoSeriousViolations(container);
  });

  it('maps a 409 erasure conflict to a safe message without leaving the page', async () => {
    server.use(
      ...handlers([]),
      http.post('/api/v1/me/privacy/erasure', () =>
        problem(409, 'MARKETPLACE_LAST_ADMIN', 'The last active administrator cannot erase their account'),
      ),
    );
    renderApp(['/privacy'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Request account deletion' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('checkbox'));
    await browser.click(within(dialog).getByRole('button', { name: 'Request deletion' }));

    expect(await screen.findByText('Deletion not available')).toBeInTheDocument();
    expect(
      screen.getByText('The last admin cannot delete their account. Add another admin first.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Request account deletion' })).toBeInTheDocument();
  });

  it('shows the mapped throttle message and keeps the current export status', async () => {
    server.use(
      ...handlers([exportRequest()]),
      http.post('/api/v1/me/privacy/exports', () =>
        problem(429, 'MARKETPLACE_EXPORT_THROTTLED', 'An export was requested within the last 24 hours'),
      ),
    );
    renderApp(['/privacy'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Request export' }));
    expect(await screen.findByText('Export limit reached')).toBeInTheDocument();
    expect(
      screen.getByText('You can request one export every 24 hours. Try again later.'),
    ).toBeInTheDocument();
    expect(screen.getByText(/Latest export: COMPLETED/)).toBeInTheDocument();
  });

  it('shows a safe message when the download link has expired', async () => {
    server.use(
      ...handlers([exportRequest()]),
      http.get('/api/v1/me/privacy/exports/export-1/download', () =>
        problem(410, 'MARKETPLACE_NOT_FOUND', 'The export link has expired'),
      ),
    );
    renderApp(['/privacy'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Download export' }));
    expect(await screen.findByText('Download link expired')).toBeInTheDocument();
    expect(screen.getByText('This download link has expired. Request a new export.')).toBeInTheDocument();
    expect(screen.getByText(/Latest export: COMPLETED/)).toBeInTheDocument();
  });

  it('signs out after a successful cancellation and asks the user to sign in again', async () => {
    let cancelled = false;
    server.use(
      ...handlers([]),
      http.post('/api/v1/me/privacy/erasure/cancel', () => {
        cancelled = true;
        return HttpResponse.json({ status: 'ACTIVE' });
      }),
      http.post('/api/v1/auth/logout', () => new HttpResponse(null, { status: 204 })),
    );
    renderApp(['/privacy'], {
      session: { ...session, user: { ...session.user, status: 'PENDING_DELETION' } },
    });
    const browser = userEvent.setup();

    expect(await screen.findByText('Account deletion pending')).toBeInTheDocument();
    await browser.click(screen.getByRole('button', { name: 'Cancel deletion' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(await screen.findByText('Account deletion cancelled')).toBeInTheDocument();
    expect(screen.getByText('Sign in again to continue.')).toBeInTheDocument();
    expect(cancelled).toBe(true);
  });
});
