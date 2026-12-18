import { useEffect, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { useToast } from '../../components/feedback/Toast';
import { isApiError } from '../../lib/errors';
import {
  privacyApi,
  type AdminPrivacyPage as AdminPrivacyPageData,
  type AdminPrivacyRequest,
} from './privacyApi';

const STATUSES = ['', 'REQUESTED', 'DEFERRED', 'COMPLETED', 'CANCELLED'] as const;
const TYPES = ['', 'EXPORT', 'ERASURE'] as const;

function formatDateTime(value: string | null): string {
  if (!value) {
    return '—';
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

interface PendingTransition {
  request: AdminPrivacyRequest;
  status: 'COMPLETED' | 'CANCELLED';
}

export function AdminPrivacyPage() {
  const { showToast } = useToast();
  const [type, setType] = useState('');
  const [status, setStatus] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<AdminPrivacyPageData | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const [transition, setTransition] = useState<PendingTransition | null>(null);
  const [transitionBusy, setTransitionBusy] = useState(false);
  const [transitionError, setTransitionError] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    privacyApi
      .adminList({ type, status, page, size: 20 })
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setData(null);
          setError(isApiError(reason) ? reason.message : 'The privacy requests could not be loaded.');
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [type, status, page, reload]);

  async function confirmTransition() {
    if (!transition) {
      return;
    }
    setTransitionError(null);
    setTransitionBusy(true);
    try {
      const updated = await privacyApi.adminUpdate(transition.request.id, transition.status);
      setData((current) =>
        current
          ? {
              ...current,
              content: current.content.map((request) => (request.id === updated.id ? updated : request)),
            }
          : current,
      );
      setAnnouncement(`Privacy request ${updated.status.toLowerCase()}.`);
      showToast({ title: 'Privacy request updated', description: `Status is now ${updated.status}.`, variant: 'success' });
      setTransition(null);
    } catch (reason) {
      if (isApiError(reason) && reason.status === 409) {
        setTransitionError('This request was already updated. Reload to see the latest state.');
        setReload((value) => value + 1);
      } else {
        setTransitionError(
          isApiError(reason) ? reason.message : 'The request could not be updated. Try again.',
        );
      }
    } finally {
      setTransitionBusy(false);
    }
  }

  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Privacy requests</h1>
        <p className="text-text-muted">
          Review export and erasure requests. Only request metadata is shown; export contents are never displayed.
        </p>
      </header>

      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>

      {announcement ? (
        <Alert variant="success" title="Privacy request updated">
          {announcement}
        </Alert>
      ) : null}

      <div className="grid gap-3 tablet:grid-cols-2 desktop:grid-cols-4">
        <label className="space-y-1 text-sm">
          <span className="font-medium">Type</span>
          <select
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-sm"
            value={type}
            onChange={(event) => {
              setType(event.target.value);
              setPage(0);
            }}
          >
            {TYPES.map((value) => (
              <option key={value || 'ALL'} value={value}>
                {value || 'All types'}
              </option>
            ))}
          </select>
        </label>
        <label className="space-y-1 text-sm">
          <span className="font-medium">Status</span>
          <select
            className="focus-ring min-h-control w-full rounded-sm border border-border-control bg-surface px-3 text-sm"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value);
              setPage(0);
            }}
          >
            {STATUSES.map((value) => (
              <option key={value || 'ALL'} value={value}>
                {value || 'All statuses'}
              </option>
            ))}
          </select>
        </label>
      </div>

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-10 w-52" label="Loading privacy requests" />
          <Skeleton className="h-40 w-full" />
        </div>
      ) : null}

      {error ? (
        <Alert variant="danger" title="Privacy requests unavailable">
          {error}
        </Alert>
      ) : null}

      {!loading && !error && data && data.content.length === 0 ? (
        <EmptyState
          title="No privacy requests"
          description="Requests that match the selected filters will appear here."
        />
      ) : null}

      {!loading && !error && data && data.content.length > 0 ? (
        <>
          <div className="hidden tablet:block">
            <table className="w-full border-collapse text-left text-sm" aria-label="Privacy requests">
              <caption className="sr-only">Privacy requests with type, status, user id and timestamps</caption>
              <thead>
                <tr className="border-b border-border">
                  <th scope="col" className="py-2 pr-3 font-semibold">User id</th>
                  <th scope="col" className="py-2 pr-3 font-semibold">Type</th>
                  <th scope="col" className="py-2 pr-3 font-semibold">Status</th>
                  <th scope="col" className="py-2 pr-3 font-semibold">Requested</th>
                  <th scope="col" className="py-2 pr-3 font-semibold">Updated</th>
                  <th scope="col" className="py-2 font-semibold">Actions</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((request) => (
                  <tr key={request.id} className="border-b border-border align-top last:border-0">
                    <th scope="row" className="max-w-[16rem] break-all py-2 pr-3 font-mono text-xs font-normal">
                      {request.userId}
                    </th>
                    <td className="py-2 pr-3">{request.type}</td>
                    <td className="py-2 pr-3">
                      <span className="rounded-sm border border-border px-2 py-0.5 text-xs font-semibold">
                        {request.status}
                      </span>
                    </td>
                    <td className="py-2 pr-3">{formatDateTime(request.requestedAt)}</td>
                    <td className="py-2 pr-3">{formatDateTime(request.updatedAt)}</td>
                    <td className="py-2">
                      <RequestActions
                        request={request}
                        onSelect={(next) => {
                          setTransitionError(null);
                          setTransition({ request, status: next });
                        }}
                      />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="space-y-3 tablet:hidden" aria-label="Privacy request cards">
            {data.content.map((request) => (
              <li key={`${request.id}-card`} className="space-y-2 rounded-sm border border-border p-3 text-sm">
                <p className="font-semibold">{request.type} · {request.status}</p>
                <p className="break-all font-mono text-xs">{request.userId}</p>
                <p>Requested {formatDateTime(request.requestedAt)}</p>
                <p>Updated {formatDateTime(request.updatedAt)}</p>
                <RequestActions
                  request={request}
                  onSelect={(next) => {
                    setTransitionError(null);
                    setTransition({ request, status: next });
                  }}
                />
              </li>
            ))}
          </ul>

          <nav aria-label="Privacy request pages" className="flex flex-wrap items-center gap-3">
            <Button variant="secondary" disabled={page === 0} onClick={() => setPage((value) => value - 1)}>
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {data.page + 1} of {Math.max(1, totalPages)} · {data.totalElements} requests
            </p>
            <Button
              variant="secondary"
              disabled={data.page + 1 >= totalPages}
              onClick={() => setPage((value) => value + 1)}
            >
              Next
            </Button>
          </nav>
        </>
      ) : null}

      <ConfirmDialog
        open={transition !== null}
        onOpenChange={(open) => {
          if (!open) {
            setTransition(null);
            setTransitionError(null);
          }
        }}
        title={transition?.status === 'COMPLETED' ? 'Complete privacy request?' : 'Cancel privacy request?'}
        description={
          transition?.status === 'COMPLETED'
            ? 'Completing records the request as fulfilled. It does not remove or change any data.'
            : transition?.request.type === 'ERASURE'
              ? 'Cancelling stops the erasure and restores the account to active.'
              : 'Cancelling records the export request as cancelled. This cannot be undone.'
        }
        confirmLabel={transition?.status === 'COMPLETED' ? 'Complete request' : 'Cancel request'}
        busy={transitionBusy}
        destructive={transition?.status === 'CANCELLED'}
        onConfirm={() => void confirmTransition()}
      >
        {transition ? (
          <div className="space-y-2 text-sm">
            <p>
              {transition.request.type} request for user <span className="font-mono text-xs">{transition.request.userId}</span>
            </p>
            <p>Current status: {transition.request.status}</p>
            {transitionError ? (
              <Alert variant="danger" title="Update failed">
                {transitionError}
              </Alert>
            ) : null}
          </div>
        ) : null}
      </ConfirmDialog>
    </section>
  );
}

function RequestActions({
  request,
  onSelect,
}: {
  request: AdminPrivacyRequest;
  onSelect: (status: 'COMPLETED' | 'CANCELLED') => void;
}) {
  if (request.status !== 'REQUESTED') {
    return <span className="text-text-muted">No action</span>;
  }
  return (
    <div className="flex flex-wrap gap-2">
      {request.type !== 'ERASURE' ? (
        <Button variant="secondary" onClick={() => onSelect('COMPLETED')}>
          Complete
        </Button>
      ) : null}
      <Button variant="ghost" onClick={() => onSelect('CANCELLED')}>
        Cancel
      </Button>
    </div>
  );
}
