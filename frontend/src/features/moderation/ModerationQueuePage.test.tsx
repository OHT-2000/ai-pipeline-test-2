import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '../../test/server';
import { renderApp } from '../../test/render';
import { problem, reportPage, reportSummary } from '../../test/moderationFixtures';

const session = {
  user: { id: 'mod-1', displayName: 'Mod One', roles: ['MODERATOR'] as Array<'MODERATOR'> },
  accessToken: 'test-token',
};

describe('moderation queue (AC-117, AC-163)', () => {
  it('lists open reports oldest first with reason, reporter, age and a review link', async () => {
    server.use(
      http.get('/api/v1/moderation/reports', () =>
        HttpResponse.json(reportPage([reportSummary()], { totalPages: 2, totalElements: 21 })),
      ),
    );
    renderApp(['/moderation'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Moderation' })).toBeInTheDocument();
    expect((await screen.findAllByText('Vintage camera')).length).toBeGreaterThan(0);
    expect(screen.getAllByText('Spam').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Bob Reporter').length).toBeGreaterThan(0);
    expect(screen.getAllByText('2 h ago').length).toBeGreaterThan(0);
    const reviews = screen.getAllByRole('link', {
      name: 'Review report report-0 for Vintage camera',
    });
    expect(reviews.length).toBeGreaterThan(0);
    expect(reviews[0]).toHaveAttribute('href', '/moderation/reports/report-0001-aaaa');
    expect(screen.getByText(/Page 1 of 2/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Moderation history' })).toHaveAttribute(
      'href',
      '/moderation/actions',
    );
  });

  it('filters by status and paginates', async () => {
    const requested: string[] = [];
    server.use(
      http.get('/api/v1/moderation/reports', ({ request }) => {
        const url = new URL(request.url, 'http://localhost');
        requested.push(`${url.searchParams.get('status')}:${url.searchParams.get('page')}`);
        return HttpResponse.json(
          reportPage([reportSummary({ id: `report-${requested.length}` })], {
            totalPages: 2,
            page: Number(url.searchParams.get('page') ?? 0),
          }),
        );
      }),
    );
    renderApp(['/moderation'], { session });
    const browser = userEvent.setup();

    await screen.findAllByText('Vintage camera');
    await browser.click(screen.getByRole('button', { name: 'Next' }));
    await waitFor(() => expect(requested).toContain('OPEN:1'));

    await browser.selectOptions(screen.getByLabelText('Status'), 'DISMISSED');
    await waitFor(() => expect(requested).toContain('DISMISSED:0'));
  });

  it('shows the empty queue state', async () => {
    server.use(http.get('/api/v1/moderation/reports', () => HttpResponse.json(reportPage([]))));
    renderApp(['/moderation'], { session });

    expect(await screen.findByText('No open reports.')).toBeInTheDocument();
  });

  it('shows a safe error, keeps the queue state and focuses the alert', async () => {
    let call = 0;
    server.use(
      http.get('/api/v1/moderation/reports', () => {
        call += 1;
        return call === 1
          ? HttpResponse.json(reportPage([reportSummary()], { totalPages: 2, totalElements: 21 }))
          : problem(500, 'MARKETPLACE_INTERNAL_ERROR');
      }),
    );
    renderApp(['/moderation'], { session });
    const browser = userEvent.setup();

    expect((await screen.findAllByText('Vintage camera')).length).toBeGreaterThan(0);
    await browser.click(screen.getByRole('button', { name: 'Next' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Something went wrong on our side. Try again.');
    await waitFor(() => expect(document.activeElement).toContainElement(alert));
    expect(screen.getAllByText('Vintage camera').length).toBeGreaterThan(0);
  });
});
