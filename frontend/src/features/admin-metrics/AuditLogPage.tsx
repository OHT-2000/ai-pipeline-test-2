import { useEffect, useRef, useState } from 'react';
import { NoAccessPage } from '../../components/pages/NoAccessPage';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { adminMetricsApi, type AuditEntry, type AuditPage } from './adminMetricsApi';
import { formatDateTime } from './metricFormat';

interface FilterValues {
  targetType: string;
  targetId: string;
  actorId: string;
}

interface FieldErrors {
  targetType?: string;
  targetId?: string;
  actorId?: string;
  page?: string;
  size?: string;
}

const EMPTY_FILTERS: FilterValues = { targetType: '', targetId: '', actorId: '' };

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function targetLabel(entry: AuditEntry): string {
  const value = [entry.targetType, entry.targetId].filter(Boolean).join(' · ');
  return value || '—';
}

export function AuditLogPage() {
  const [targetType, setTargetType] = useState('');
  const [targetId, setTargetId] = useState('');
  const [actorId, setActorId] = useState('');
  const [filters, setFilters] = useState<FilterValues>(EMPTY_FILTERS);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AuditPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [forbidden, setForbidden] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [announcement, setAnnouncement] = useState('');
  const [retryAfter, setRetryAfter] = useState(0);
  const [reload, setReload] = useState(0);
  const targetTypeRef = useRef<HTMLSelectElement>(null);
  const targetIdRef = useRef<HTMLInputElement>(null);
  const actorIdRef = useRef<HTMLInputElement>(null);
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    setForbidden(false);
    adminMetricsApi
      .audit({ ...filters, page, size: 20 })
      .then((result) => {
        if (!cancelled) {
          setData(result);
          setAnnouncement('Showing audit entries for the selected filters.');
        }
      })
      .catch((reason: unknown) => {
        if (cancelled) {
          return;
        }
        setData(null);
        if (isApiError(reason)) {
          if (reason.status === 403) {
            setForbidden(true);
            return;
          }
          if (reason.status === 400) {
            const next: FieldErrors = {};
            for (const violation of reason.violations) {
              if (violation.field === 'targetType') {
                next.targetType = violation.message;
              }
              if (violation.field === 'targetId') {
                next.targetId = violation.message;
              }
              if (violation.field === 'actorId') {
                next.actorId = violation.message;
              }
              if (violation.field === 'page') {
                next.page = violation.message;
              }
              if (violation.field === 'size') {
                next.size = violation.message;
              }
            }
            if (Object.keys(next).length === 0) {
              next.targetId = 'Check the filter values and try again.';
            }
            setFieldErrors(next);
            return;
          }
          if (reason.status === 429) {
            setRetryAfter(reason.retryAfterSeconds ?? 30);
            return;
          }
        }
        setError(reason);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [filters, page, reload]);

  useEffect(() => {
    if (fieldErrors.targetType) {
      targetTypeRef.current?.focus();
    } else if (fieldErrors.targetId) {
      targetIdRef.current?.focus();
    } else if (fieldErrors.actorId) {
      actorIdRef.current?.focus();
    }
  }, [fieldErrors]);

  useEffect(() => {
    if (error) {
      errorRef.current?.focus();
    }
  }, [error]);

  useEffect(() => {
    if (retryAfter <= 0) {
      return undefined;
    }
    const timer = window.setTimeout(() => setRetryAfter(0), retryAfter * 1000);
    return () => window.clearTimeout(timer);
  }, [retryAfter]);

  if (forbidden) {
    return <NoAccessPage />;
  }

  function applyFilters() {
    const next: FieldErrors = {};
    if (targetId.trim() && !UUID_PATTERN.test(targetId.trim())) {
      next.targetId = 'Use a valid id.';
    }
    if (actorId.trim() && !UUID_PATTERN.test(actorId.trim())) {
      next.actorId = 'Use a valid id.';
    }
    setFieldErrors(next);
    if (Object.keys(next).length > 0) {
      return;
    }
    setRetryAfter(0);
    setPage(0);
    setFilters({ targetType, targetId: targetId.trim(), actorId: actorId.trim() });
  }

  function clearFilters() {
    setTargetType('');
    setTargetId('');
    setActorId('');
    setFieldErrors({});
    setPage(0);
    setFilters(EMPTY_FILTERS);
  }

  const apiError = isApiError(error) ? error : null;
  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Audit log</h1>
        <p className="text-text-muted">
          Privileged actions only. The table shows pseudonymous actor ids, never personal data.
        </p>
      </header>

      <form
        className="grid gap-3 tablet:grid-cols-2 desktop:grid-cols-4"
        onSubmit={(event) => {
          event.preventDefault();
          applyFilters();
        }}
      >
        <FormField id="audit-target-type" label="Target type" error={fieldErrors.targetType}>
          <select
            ref={targetTypeRef}
            id="audit-target-type"
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-sm"
            value={targetType}
            aria-invalid={Boolean(fieldErrors.targetType) || undefined}
            aria-describedby={fieldDescriptionIds('audit-target-type', { error: fieldErrors.targetType })}
            onChange={(event) => setTargetType(event.target.value)}
          >
            <option value="">Any target</option>
            <option value="LISTING">Listing</option>
            <option value="USER">User</option>
            <option value="COMMENT">Comment</option>
            <option value="REPORT">Report</option>
            <option value="CATEGORY">Category</option>
          </select>
        </FormField>
        <FormField id="audit-target-id" label="Target id" help="Optional UUID" error={fieldErrors.targetId}>
          <Input
            ref={targetIdRef}
            id="audit-target-id"
            value={targetId}
            invalid={Boolean(fieldErrors.targetId)}
            aria-describedby={fieldDescriptionIds('audit-target-id', {
              help: 'Optional UUID',
              error: fieldErrors.targetId,
            })}
            onChange={(event) => setTargetId(event.target.value)}
          />
        </FormField>
        <FormField id="audit-actor-id" label="Actor id" help="Optional UUID" error={fieldErrors.actorId}>
          <Input
            ref={actorIdRef}
            id="audit-actor-id"
            value={actorId}
            invalid={Boolean(fieldErrors.actorId)}
            aria-describedby={fieldDescriptionIds('audit-actor-id', {
              help: 'Optional UUID',
              error: fieldErrors.actorId,
            })}
            onChange={(event) => setActorId(event.target.value)}
          />
        </FormField>
        <div className="flex min-h-control items-end gap-2">
          <Button type="submit" disabled={retryAfter > 0}>
            Apply
          </Button>
          <Button type="button" variant="secondary" onClick={clearFilters}>
            Clear
          </Button>
        </div>
      </form>

      {retryAfter > 0 ? (
        <Alert variant="warning" title="Too many requests">
          Try again in {retryAfter} seconds.
        </Alert>
      ) : null}

      {error ? (
        <div ref={errorRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert
            variant="danger"
            title={apiError?.status === 503 ? 'Service temporarily unavailable' : 'Audit log unavailable'}
            action={
              <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
                Try again
              </Button>
            }
          >
            {apiError?.message ?? 'The audit log could not be loaded.'}
            {apiError?.correlationId ? (
              <span className="mt-1 block font-mono text-xs">
                Correlation id: {apiError.correlationId}
              </span>
            ) : null}
          </Alert>
        </div>
      ) : loading ? (
        <div className="space-y-2">
          <Skeleton className="h-12 w-full" label="Loading audit entries" />
          <Skeleton className="h-12 w-full" />
          <Skeleton className="h-12 w-full" />
        </div>
      ) : data && data.content.length === 0 ? (
        <EmptyState
          title="No audit entries found."
          description="Try different filters or clear them to see recent privileged actions."
          action={
            <Button variant="secondary" onClick={clearFilters}>
              Clear filters
            </Button>
          }
        />
      ) : data ? (
        <>
          <p role="status" aria-live="polite" className="text-sm text-text-muted">
            {announcement}
          </p>

          <div className="hidden overflow-x-auto rounded-md border border-border tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Audit entries</caption>
              <thead className="bg-surface-muted text-xs uppercase tracking-wide text-text-muted">
                <tr>
                  <th scope="col" className="px-3 py-2">Time</th>
                  <th scope="col" className="px-3 py-2">Actor</th>
                  <th scope="col" className="px-3 py-2">Action</th>
                  <th scope="col" className="px-3 py-2">Target</th>
                  <th scope="col" className="px-3 py-2">Reason</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((entry) => (
                  <tr key={entry.id} className="border-t border-border align-top">
                    <td className="whitespace-nowrap px-3 py-3">{formatDateTime(entry.time)}</td>
                    <td className="px-3 py-3">
                      <span className="block break-all font-mono text-xs">
                        {entry.actorId ?? 'System'}
                      </span>
                      {entry.actorRoles ? (
                        <span className="mt-1 block text-xs text-text-muted">{entry.actorRoles}</span>
                      ) : null}
                    </td>
                    <td className="px-3 py-3">{entry.action}</td>
                    <td className="px-3 py-3 break-all">{targetLabel(entry)}</td>
                    <td className="px-3 py-3">{entry.reasonCode ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="space-y-3 tablet:hidden">
            {data.content.map((entry) => (
              <li key={entry.id} className="min-w-0 rounded-md border border-border bg-surface p-4">
                <p className="font-semibold">{entry.action}</p>
                <p className="mt-1 text-sm text-text-muted">{formatDateTime(entry.time)}</p>
                <dl className="mt-3 space-y-2 text-sm">
                  <div>
                    <dt className="text-text-muted">Actor</dt>
                    <dd className="break-all font-mono text-xs">{entry.actorId ?? 'System'}</dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Target</dt>
                    <dd className="break-all">{targetLabel(entry)}</dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Reason</dt>
                    <dd>{entry.reasonCode ?? '—'}</dd>
                  </div>
                </dl>
              </li>
            ))}
          </ul>

          <nav aria-label="Audit log pagination" className="flex flex-wrap items-center justify-between gap-3">
            <Button variant="secondary" disabled={page === 0} onClick={() => setPage((value) => value - 1)}>
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {page + 1} of {Math.max(1, totalPages)} · {data.totalElements} entries
            </p>
            <Button
              variant="secondary"
              disabled={page + 1 >= totalPages}
              onClick={() => setPage((value) => value + 1)}
            >
              Next
            </Button>
          </nav>
        </>
      ) : null}
    </section>
  );
}
