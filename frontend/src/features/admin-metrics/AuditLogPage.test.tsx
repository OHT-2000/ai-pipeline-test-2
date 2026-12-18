import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { renderApp } from '../../test/render';
import { server } from '../../test/server';
import { expectNoSeriousViolations } from '../../test/axe';
import type { Session } from '../../lib/auth';
import type { AuditEntry, AuditPage } from './adminMetricsApi';

const ADMIN: Session = {
  user: { id: 'admin-1', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'admin-token',
};

const ACTOR = '11111111-1111-4111-8111-111111111111';
const TARGET = '22222222-2222-4222-8222-222222222222';

const ENTRIES: AuditEntry[] = [
  {
    id: 2,
    time: '2026-03-11T10:00:00Z',
    actorId: ACTOR,
    actorRoles: 'MODERATOR,ADMIN',
    action: 'HIDE_LISTING',
    targetType: 'LISTING',
    targetId: TARGET,
    reasonCode: 'PROHIBITED_ITEM',
    correlationId: 'corr-1',
  },
  {
    id: 1,
    time: '2026-03-10T09:00:00Z',
    actorId: ACTOR,
    actorRoles: 'ADMIN',
    action: 'SUSPEND_USER',
    targetType: 'USER',
    targetId: TARGET,
    reasonCode: null,
    correlationId: 'corr-2',
  },
];

function auditPage(content: AuditEntry[], page = 0, totalPages = 1): AuditPage {
  return { content, page, size: 20, totalElements: content.length, totalPages };
}

function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail: 'Error', ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );
}

describe('admin audit log (AC-135, AC-136, AC-137)', () => {
  it('renders a paginated audit table without personal data', async () => {
    server.use(http.get('/api/v1/admin/audit', () => HttpResponse.json(auditPage(ENTRIES))));

    const rendered = renderApp(['/admin/audit'], { session: ADMIN });

    expect(await screen.findByRole('heading', { level: 1, name: 'Audit log' })).toBeInTheDocument();
    const table = await screen.findByRole('table', { name: 'Audit entries' });
    expect(within(table).getByText('HIDE_LISTING')).toBeInTheDocument();
    expect(within(table).getByText('SUSPEND_USER')).toBeInTheDocument();
    expect(within(table).getAllByText(ACTOR).length).toBeGreaterThan(0);
    expect(within(table).getAllByText(/LISTING/).length).toBeGreaterThan(0);
    expect(within(table).getByText('PROHIBITED_ITEM')).toBeInTheDocument();
    expect(screen.queryByText(/@/)).not.toBeInTheDocument();
    expect(screen.getByText(/Showing audit entries for the selected filters/)).toBeInTheDocument();
    await expectNoSeriousViolations(rendered.container);
  });

  it('shows a loading state before the response arrives', async () => {
    server.use(
      http.get('/api/v1/admin/audit', async () => {
        await new Promise((resolve) => window.setTimeout(resolve, 30));
        return HttpResponse.json(auditPage(ENTRIES));
      }),
    );

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(screen.getByText('Loading audit entries')).toBeInTheDocument();
    expect(await screen.findByRole('table', { name: 'Audit entries' })).toBeInTheDocument();
  });

  it('shows the empty state when no audit rows match', async () => {
    server.use(http.get('/api/v1/admin/audit', () => HttpResponse.json(auditPage([]))));

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(await screen.findByText('No audit entries found.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Clear filters' })).toBeInTheDocument();
  });

  it('applies target and actor filters and resets pagination', async () => {
    let requested = '';
    server.use(
      http.get('/api/v1/admin/audit', ({ request }) => {
        requested = request.url;
        return HttpResponse.json(auditPage(ENTRIES));
      }),
    );
    const user = userEvent.setup();

    renderApp(['/admin/audit'], { session: ADMIN });
    await screen.findByRole('table', { name: 'Audit entries' });
    await user.selectOptions(screen.getByLabelText('Target type'), 'LISTING');
    await user.type(screen.getByLabelText('Target id'), TARGET);
    await user.type(screen.getByLabelText('Actor id'), ACTOR);
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    await waitFor(() => expect(requested).toContain('targetType=LISTING'));
    expect(requested).toContain(`targetId=${TARGET}`);
    expect(requested).toContain(`actorId=${ACTOR}`);
    expect(requested).toContain('page=0');
  });

  it('rejects an invalid target id before calling the API', async () => {
    server.use(http.get('/api/v1/admin/audit', () => HttpResponse.json(auditPage(ENTRIES))));
    const user = userEvent.setup();

    renderApp(['/admin/audit'], { session: ADMIN });
    await screen.findByRole('table', { name: 'Audit entries' });
    await user.type(screen.getByLabelText('Target id'), 'not-a-uuid');
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    expect(screen.getByText('Use a valid id.')).toBeInTheDocument();
    expect(screen.getByLabelText('Target id')).toHaveAttribute('aria-invalid', 'true');
  });

  it('offers CATEGORY and accepts any UUID the backend accepts', async () => {
    let requested = '';
    server.use(
      http.get('/api/v1/admin/audit', ({ request }) => {
        requested = request.url;
        return HttpResponse.json(auditPage(ENTRIES));
      }),
    );
    const user = userEvent.setup();
    const allZero = '00000000-0000-0000-0000-000000000000';
    const futureUuid = '01890b2c-1a2b-7c3d-8e4f-123456789abc';

    renderApp(['/admin/audit'], { session: ADMIN });
    await screen.findByRole('table', { name: 'Audit entries' });
    expect(screen.getByRole('option', { name: 'Category' })).toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Target type'), 'CATEGORY');
    await user.type(screen.getByLabelText('Target id'), allZero);
    await user.type(screen.getByLabelText('Actor id'), futureUuid);
    await user.click(screen.getByRole('button', { name: 'Apply' }));

    await waitFor(() => expect(requested).toContain('targetType=CATEGORY'));
    expect(requested).toContain(`targetId=${allZero}`);
    expect(requested).toContain(`actorId=${futureUuid}`);
    expect(screen.queryByText('Use a valid id.')).not.toBeInTheDocument();
  });

  it('maps a server 400 to the field that failed', async () => {
    server.use(
      http.get('/api/v1/admin/audit', () =>
        problem(400, 'MARKETPLACE_INVALID_FILTER', {
          errors: [{ field: 'targetId', message: 'Use a valid target id' }],
        }),
      ),
    );

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(await screen.findByText('Use a valid target id')).toBeInTheDocument();
    expect(screen.getByLabelText('Target id')).toHaveAttribute('aria-invalid', 'true');
  });

  it('shows the no-access state for a forbidden response', async () => {
    server.use(http.get('/api/v1/admin/audit', () => problem(403, 'MARKETPLACE_FORBIDDEN')));

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
  });

  it('shows the retry delay for a 429 response', async () => {
    server.use(
      http.get('/api/v1/admin/audit', () =>
        HttpResponse.json(
          { status: 429, code: 'MARKETPLACE_RATE_LIMITED', detail: 'Too many requests' },
          { status: 429, headers: { 'Content-Type': 'application/problem+json', 'Retry-After': '5' } },
        ),
      ),
    );

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(await screen.findByText('Try again in 5 seconds.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Apply' })).toBeDisabled();
  });

  it('shows a safe retry banner with the correlation id for a 5xx response', async () => {
    server.use(
      http.get('/api/v1/admin/audit', () =>
        problem(503, 'MARKETPLACE_DEPENDENCY_UNAVAILABLE', { instance: 'corr-audit-1' }),
      ),
    );

    renderApp(['/admin/audit'], { session: ADMIN });
    expect(await screen.findByText('Service temporarily unavailable')).toBeInTheDocument();
    expect(screen.getAllByText(/Correlation id: corr-audit-1/).length).toBeGreaterThan(0);
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
  });

  it('paginates to the next page', async () => {
    let requested = '';
    server.use(
      http.get('/api/v1/admin/audit', ({ request }) => {
        requested = request.url;
        return HttpResponse.json(auditPage(ENTRIES, 0, 2));
      }),
    );
    const user = userEvent.setup();

    renderApp(['/admin/audit'], { session: ADMIN });
    await screen.findByRole('table', { name: 'Audit entries' });
    await user.click(screen.getByRole('button', { name: 'Next' }));

    await waitFor(() => expect(requested).toContain('page=1'));
    expect(screen.getByText(/Page 2 of 2/)).toBeInTheDocument();
  });
});
