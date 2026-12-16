import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { problem, reportPage, reportSummary } from '../../test/moderationFixtures';

const session = {
  user: { id: 'mod-1', displayName: 'Mod One', roles: ['MODERATOR'] as Array<'MODERATOR'> },
  accessToken: 'test-token',
};

describe('report review (AC-117, AC-118, AC-163, AC-222)', () => {
  it('renders the report and its target', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Report review' })).toBeInTheDocument();
    expect(await screen.findByText('Vintage camera')).toBeInTheDocument();
    expect(screen.getByText('Jane Seller')).toBeInTheDocument();
    expect(screen.getByText('Repeated spam posts.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Hide listing' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Suspend user' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Resolve as actioned' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Dismiss report' })).toBeInTheDocument();
  });

  it('hides a listing through a confirmation dialog that names the target and announces the new state', async () => {
    let payload: unknown = null;
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.post('/api/v1/moderation/listings/:id/hide', async ({ request }) => {
        payload = await request.json();
        return HttpResponse.json({ listingId: 'listing-1', status: 'SUSPENDED' });
      }),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Hide listing' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Hide “Vintage camera” from the catalog/)).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Cancel' })).toHaveFocus();

    await browser.selectOptions(within(dialog).getByLabelText(/Reason/), 'FRAUD');
    await browser.type(within(dialog).getByLabelText(/Notes/), 'Counterfeit');
    await browser.click(within(dialog).getByRole('button', { name: 'Hide listing' }));

    expect(await screen.findByText(/Listing “Vintage camera” is now Suspended/)).toBeInTheDocument();
    expect(payload).toMatchObject({ reasonCode: 'FRAUD', notes: 'Counterfeit' });
    expect(await screen.findByRole('button', { name: 'Restore listing' })).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('keeps the report unchanged and focuses the alert on a self-moderation error', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.post('/api/v1/moderation/listings/:id/hide', () =>
        problem(403, 'MARKETPLACE_SELF_MODERATION'),
      ),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Hide listing' }));
    const dialog = await screen.findByRole('dialog');
    await browser.selectOptions(within(dialog).getByLabelText(/Reason/), 'SPAM');
    await browser.click(within(dialog).getByRole('button', { name: 'Hide listing' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('You cannot moderate your own content or account.');
    await waitFor(() => expect(document.activeElement).toContainElement(alert));
    expect(within(dialog).getByRole('button', { name: 'Hide listing' })).toBeEnabled();
    expect(screen.queryByText(/is now Suspended/)).not.toBeInTheDocument();
  });

  it('reports a resolved conflict with a mapped message and keeps the report open', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.post('/api/v1/moderation/reports/:id/resolve', () =>
        problem(409, 'MARKETPLACE_INVALID_STATE_TRANSITION'),
      ),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Resolve as actioned' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Resolve the report on “Vintage camera” as actioned/)).toBeInTheDocument();
    await browser.click(within(dialog).getByRole('button', { name: 'Resolve as actioned' }));

    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent('This action is not available in the current state.');
    expect(screen.getByRole('button', { name: 'Resolve as actioned' })).toBeInTheDocument();
  });

  it('resolves a report and removes the open actions', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([reportSummary()]))),
      http.post('/api/v1/moderation/reports/:id/resolve', () =>
        HttpResponse.json(
          reportSummary({
            status: 'DISMISSED',
            resolvedAt: new Date().toISOString(),
            resolutionOutcome: 'DISMISSED',
          }),
        ),
      ),
    );
    renderApp(['/moderation/reports/report-0001-aaaa'], { session });
    const browser = userEvent.setup();

    await browser.click(await screen.findByRole('button', { name: 'Dismiss report' }));
    const dialog = await screen.findByRole('dialog');
    await browser.click(within(dialog).getByRole('button', { name: 'Dismiss report' }));

    expect(
      await screen.findByText('Report dismissed and removed from the open queue.'),
    ).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Dismiss report' })).not.toBeInTheDocument(),
    );
    expect(screen.getByText(/cannot be reopened/)).toBeInTheDocument();
  });

  it('shows the not-available state for an unknown report', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () => HttpResponse.json({ ...reportPage([reportSummary()]), content: [], totalElements: 0, totalPages: 0 })),
    );
    renderApp(['/moderation/reports/missing'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Report review' })).toBeInTheDocument();
    expect(await screen.findByText('This report is not available')).toBeInTheDocument();
  });
});
