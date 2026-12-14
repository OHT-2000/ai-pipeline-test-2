import { useEffect, useState } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { server } from '../../test/server';
import { Providers, renderWithProviders } from '../../test/render';
import { apiClient } from '../../lib/apiClient';
import { clearDependencyFailure } from '../../lib/dependencyStatus';
import type { ApiError } from '../../lib/errors';
import { ErrorDetail } from './ErrorDetail';
import { ErrorBoundary } from './ErrorBoundary';
import { DependencyBanner } from './DependencyBanner';

afterEach(() => clearDependencyFailure());

function ErrorProbe() {
  const [error, setError] = useState<ApiError | null>(null);
  useEffect(() => {
    apiClient.get('/probe').catch((reason: unknown) => setError(reason as ApiError));
  }, []);
  return error ? <ErrorDetail error={error} /> : <p>Loading</p>;
}

describe('rendered error detail (AC-012)', () => {
  it('renders the mapped message, code and correlation id for a 409', async () => {
    server.use(
      http.get('/api/v1/probe', () =>
        HttpResponse.json(
          {
            code: 'MARKETPLACE_BID_TOO_LOW',
            status: 409,
            instance: 'corr-6f0c1a9e',
            meta: { minimumAcceptableAmountMinor: 1050 },
          },
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );

    renderWithProviders(<ErrorProbe />);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(/your bid is too low\. the minimum is 10,50/i);
    expect(alert).toHaveTextContent('Code: MARKETPLACE_BID_TOO_LOW');
    expect(alert).toHaveTextContent('Correlation id: corr-6f0c1a9e');
  });

  it('renders the generic safe message for an unmapped code', async () => {
    server.use(
      http.get('/api/v1/probe', () =>
        HttpResponse.json(
          { code: 'MARKETPLACE_UNHEARD_OF', status: 400, detail: 'server prose' },
          { status: 400, headers: { 'Content-Type': 'application/problem+json' } },
        ),
      ),
    );

    renderWithProviders(<ErrorProbe />);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Something went wrong. Try again.');
    expect(alert).not.toHaveTextContent('server prose');
    expect(alert).toHaveTextContent('Code: MARKETPLACE_UNHEARD_OF');
  });
});

describe('error boundary (AC-017)', () => {
  it('renders a recoverable page with a safe message and correlation id', async () => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => {});
    function Boom(): never {
      throw new Error('sensitive internals');
    }

    renderWithProviders(
      <MemoryRouter>
        <ErrorBoundary>
          <Boom />
        </ErrorBoundary>
      </MemoryRouter>,
    );

    const heading = screen.getByRole('heading', { level: 1, name: 'Something went wrong' });
    expect(heading).toHaveFocus();
    expect(screen.getByText(/correlation id:/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /go to home/i })).toHaveAttribute('href', '/');
    expect(screen.queryByText(/sensitive internals/)).not.toBeInTheDocument();
    consoleError.mockRestore();
  });
});

describe('dependency failure banner (AC-017)', () => {
  it('shows a persistent retry banner for a 503 and clears it after a successful retry', async () => {
    let failing = true;
    server.use(
      http.get('/api/v1/probe', () =>
        failing
          ? HttpResponse.json(
              { code: 'MARKETPLACE_DEPENDENCY_UNAVAILABLE', status: 503, instance: 'corr-503' },
              { status: 503, headers: { 'Content-Type': 'application/problem+json' } },
            )
          : HttpResponse.json({ ok: true }),
      ),
    );

    function Probe() {
      useEffect(() => {
        apiClient.get('/probe').catch(() => {});
      }, []);
      return null;
    }

    const user = userEvent.setup();
    render(
      <Providers>
        <Probe />
        <DependencyBanner />
      </Providers>,
    );

    expect(
      await screen.findByText(/the service is temporarily unavailable\. your changes were not saved\./i),
    ).toBeInTheDocument();
    expect(screen.getByText(/correlation id: corr-503/i)).toBeInTheDocument();

    failing = false;
    await user.click(screen.getByRole('button', { name: 'Retry' }));

    await waitFor(() =>
      expect(
        screen.queryByText(/the service is temporarily unavailable\. your changes were not saved\./i),
      ).not.toBeInTheDocument(),
    );
  });
});
