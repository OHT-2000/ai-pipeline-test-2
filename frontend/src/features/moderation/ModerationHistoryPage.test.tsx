import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { actionPage, moderationAction, problem } from '../../test/moderationFixtures';

const session = {
  user: { id: 'mod-1', displayName: 'Mod One', roles: ['MODERATOR'] as Array<'MODERATOR'> },
  accessToken: 'test-token',
};

describe('moderation history (AC-190)', () => {
  it('lists actions newest first with actor, target, reason and notes', async () => {
    server.use(
      http.get('/api/v1/moderation/actions', () =>
        HttpResponse.json(
          actionPage(
            [
              moderationAction({ id: 'action-2', action: 'RESOLVE_REPORT', targetType: 'REPORT' }),
              moderationAction({ id: 'action-1' }),
            ],
            { totalPages: 2, totalElements: 21 },
          ),
        ),
      ),
    );
    renderApp(['/moderation/actions'], { session });

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Moderation history' }),
    ).toBeInTheDocument();
    const rows = await screen.findAllByRole('row');
    expect(rows[1]).toHaveTextContent('Report resolved');
    expect(rows[2]).toHaveTextContent('Listing hidden');
    expect(screen.getAllByText('Mod One').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Fraud or scam').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Counterfeit goods').length).toBeGreaterThan(0);
    expect(screen.getByText(/Page 1 of 2/)).toBeInTheDocument();
    expect(screen.queryByText(/@example\.test/)).not.toBeInTheDocument();
  });

  it('filters by target type and target id', async () => {
    const requests: string[] = [];
    server.use(
      http.get('/api/v1/moderation/actions', ({ request }) => {
        const url = new URL(request.url, 'http://localhost');
        requests.push(
          `${url.searchParams.get('targetType') ?? 'ALL'}:${url.searchParams.get('targetId') ?? 'ANY'}`,
        );
        return HttpResponse.json(actionPage([moderationAction()]));
      }),
    );
    renderApp(['/moderation/actions'], { session });
    const browser = userEvent.setup();

    await screen.findAllByText('Listing hidden');
    await browser.selectOptions(screen.getByLabelText('Target type'), 'LISTING');
    await waitFor(() => expect(requests).toContain('LISTING:ANY'));

    await browser.type(screen.getByLabelText('Target id'), 'listing-1');
    await browser.click(screen.getByRole('button', { name: 'Apply filters' }));
    await waitFor(() => expect(requests).toContain('LISTING:listing-1'));

    await browser.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(requests).toContain('ALL:ANY'));
  });

  it('shows the empty history state', async () => {
    server.use(
      http.get('/api/v1/moderation/actions', () => HttpResponse.json(actionPage([]))),
    );
    renderApp(['/moderation/actions'], { session });

    expect(await screen.findByText('No moderation actions.')).toBeInTheDocument();
  });

  it('shows a safe error and focuses the alert', async () => {
    server.use(
      http.get('/api/v1/moderation/actions', () => problem(403, 'MARKETPLACE_FORBIDDEN')),
    );
    renderApp(['/moderation/actions'], { session });

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('You do not have permission to do that.');
    await waitFor(() => expect(document.activeElement).toContainElement(alert));
  });
});
