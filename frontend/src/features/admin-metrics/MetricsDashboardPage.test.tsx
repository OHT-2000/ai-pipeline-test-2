import { describe, expect, it } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import { expectNoSeriousViolations } from '../../test/axe';
import type { Session } from '../../lib/auth';
import type { MetricsResponse } from './adminMetricsApi';

const ADMIN: Session = {
  user: { id: 'admin-1', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'admin-token',
};

const METRICS: MetricsResponse = {
  from: '2026-03-10',
  to: '2026-03-12',
  metrics: [
    { name: 'registrations_total', points: [{ date: '2026-03-10', value: 2 }, { date: '2026-03-12', value: 3 }] },
    { name: 'comments_total', points: [{ date: '2026-03-11', value: 4 }] },
    { name: 'ratings_total', points: [{ date: '2026-03-11', value: 2 }] },
    { name: 'rating_score_total', points: [{ date: '2026-03-11', value: 9 }] },
    { name: 'rating_average_milli', points: [{ date: '2026-03-11', value: 4500 }] },
    { name: 'scheduled_job_failures_total', points: [{ date: '2026-03-12', value: 1 }] },
  ],
};

function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'Error', ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin metrics dashboard (AC-136, AC-137)', () => {
  it('renders populated metric cards with text alternatives and announces the range', async () => {
    server.use(http.get('/api/v1/admin/metrics', () => HttpResponse.json(METRICS)));

    const rendered = renderApp(['/admin/metrics'], { session: ADMIN });

    expect(await screen.findByRole('heading', { level: 1, name: 'Metrics' })).toBeInTheDocument();
    expect(screen.getByText('Aggregated data only - no personal information.')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { level: 2, name: 'Comments' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 2, name: 'Rating average' })).toBeInTheDocument();
    expect(screen.getAllByText('4.50 / 5').length).toBeGreaterThan(0);
    expect(screen.getByRole('heading', { level: 2, name: 'Scheduled job failures' })).toBeInTheDocument();
    expect(screen.getByText(/Showing metrics from 2026-03-10 to 2026-03-12/)).toBeInTheDocument();
    expect(screen.getAllByText(/Daily values for/).length).toBeGreaterThan(0);
    expect(screen.getAllByText('Mar 11, 2026').length).toBeGreaterThan(0);
    await expectNoSeriousViolations(rendered.container);
  });

  it('shows the empty state when the range has no points', async () => {
    server.use(
      http.get('/api/v1/admin/metrics', () =>
        HttpResponse.json({ from: '2026-03-10', to: '2026-03-12', metrics: [] }),
      ),
    );

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(await screen.findByText('No data for this period.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Change date range' })).toBeInTheDocument();
  });

  it('shows a loading state before the response arrives', async () => {
    server.use(
      http.get('/api/v1/admin/metrics', async () => {
        await new Promise((resolve) => window.setTimeout(resolve, 30));
        return HttpResponse.json(METRICS);
      }),
    );

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(screen.getByText('Loading metrics')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { level: 2, name: 'Comments' })).toBeInTheDocument();
  });

  it('rejects an inverted client-side range with a field-level error', async () => {
    server.use(http.get('/api/v1/admin/metrics', () => HttpResponse.json(METRICS)));
    const user = userEvent.setup();

    renderApp(['/admin/metrics'], { session: ADMIN });
    await screen.findByRole('heading', { level: 1, name: 'Metrics' });
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-03-14' } });
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-03-10' } });
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    expect(screen.getByText('The start date must not be after the end date.')).toBeInTheDocument();
    expect(screen.getByLabelText('To')).toHaveAttribute('aria-invalid', 'true');
  });

  it('applies a new date range and announces the updated range', async () => {
    const requested: string[] = [];
    server.use(
      http.get('/api/v1/admin/metrics', ({ request }) => {
        requested.push(request.url);
        const url = new URL(request.url);
        return HttpResponse.json({
          from: url.searchParams.get('from') ?? '',
          to: url.searchParams.get('to') ?? '',
          metrics: METRICS.metrics,
        });
      }),
    );
    const user = userEvent.setup();

    renderApp(['/admin/metrics'], { session: ADMIN });
    await screen.findByRole('heading', { level: 1, name: 'Metrics' });
    fireEvent.change(screen.getByLabelText('From'), { target: { value: '2026-03-01' } });
    fireEvent.change(screen.getByLabelText('To'), { target: { value: '2026-03-05' } });
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    await waitFor(() =>
      expect(
        requested.some((url) => url.includes('from=2026-03-01') && url.includes('to=2026-03-05')),
      ).toBe(true),
    );
    expect(
      await screen.findByText(/Showing metrics from 2026-03-01 to 2026-03-05/),
    ).toBeInTheDocument();
  });

  it('maps a server 400 to the field that failed', async () => {
    server.use(
      http.get('/api/v1/admin/metrics', () =>
        problem(400, 'MARKETPLACE_INVALID_FILTER', {
          errors: [{ field: 'to', message: 'The start date must not be after the end date' }],
        }),
      ),
    );

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(
      await screen.findByText('The start date must not be after the end date'),
    ).toBeInTheDocument();
  });

  it('shows the no-access state for a forbidden response', async () => {
    server.use(http.get('/api/v1/admin/metrics', () => problem(403, 'MARKETPLACE_FORBIDDEN')));

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });

  it('shows the retry delay for a 429 response', async () => {
    server.use(
      http.get('/api/v1/admin/metrics', () =>
        HttpResponse.json(
          { status: 429, code: 'MARKETPLACE_RATE_LIMITED', detail: 'Too many requests' },
          { status: 429, headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '7' } },
        ),
      ),
    );

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(await screen.findByText('Try again in 7 seconds.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Apply' })).toBeDisabled();
  });

  it('shows a safe retry banner with the correlation id for a 5xx response', async () => {
    server.use(
      http.get('/api/v1/admin/metrics', () =>
        problem(500, 'MARKETPLACE_INTERNAL_ERROR', { instance: 'corr-metrics-1' }),
      ),
    );

    renderApp(['/admin/metrics'], { session: ADMIN });
    expect(await screen.findByText('Metrics unavailable')).toBeInTheDocument();
    expect(screen.getByText(/Correlation id: corr-metrics-1/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });
});
