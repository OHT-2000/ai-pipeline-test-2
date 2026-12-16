import { useEffect, useState } from 'react';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { isApiError } from '../../lib/errors';
import { moderationApi } from './moderationApi';
import {
  ACTION_LABELS,
  TARGET_TYPE_LABELS,
  TARGET_TYPE_OPTIONS,
  formatDateTime,
  reasonLabel,
  type ModerationActionPage,
} from './moderationTypes';

/**
 * Moderation history `/moderation/actions` (FR-1009, AC-190). Newest first, filterable by target, and
 * free of personal data beyond display names.
 */
export function ModerationHistoryPage() {
  const [targetType, setTargetType] = useState('');
  const [targetId, setTargetId] = useState('');
  const [appliedTargetId, setAppliedTargetId] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ModerationActionPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    moderationApi
      .listActions({ targetType, targetId: appliedTargetId, page, size: 20 })
      .then((result) => {
        if (!cancelled) {
          setData(result);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setError(reason);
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
  }, [targetType, appliedTargetId, page, reload]);

  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <p className="text-sm">
          <AppLink to="/moderation" className="font-medium text-primary underline underline-offset-2">
            Back to the moderation queue
          </AppLink>
        </p>
        <h1>Moderation history</h1>
        <p className="text-text-muted">
          Every moderation action is recorded with the acting moderator, the target and the reason. Records
          cannot be changed or deleted.
        </p>
      </header>

      <form
        className="grid gap-3 rounded-md border border-border bg-surface p-4 tablet:grid-cols-3"
        onSubmit={(event) => {
          event.preventDefault();
          setPage(0);
          setAppliedTargetId(targetId.trim());
        }}
      >
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Target type</span>
          <select
            className="focus-ring min-h-control rounded-sm border border-border-control bg-surface px-3 text-base"
            value={targetType}
            onChange={(event) => {
              setTargetType(event.target.value);
              setPage(0);
            }}
          >
            <option value="">All targets</option>
            {TARGET_TYPE_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Target id</span>
          <Input
            value={targetId}
            placeholder="Optional UUID"
            onChange={(event) => setTargetId(event.target.value)}
          />
        </label>
        <div className="flex items-end gap-3">
          <Button type="submit">Apply filters</Button>
          <Button
            type="button"
            variant="secondary"
            onClick={() => {
              setTargetType('');
              setTargetId('');
              setAppliedTargetId('');
              setPage(0);
            }}
          >
            Clear filters
          </Button>
        </div>
      </form>

      {error ? (
        <div className="space-y-3">
          <ErrorSummary
            title="The moderation history is unavailable"
            message={isApiError(error) ? error.message : 'The history could not be loaded.'}
            correlationId={isApiError(error) ? error.correlationId : undefined}
          />
          <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
            Try again
          </Button>
        </div>
      ) : null}

      {loading && !data ? (
        <div className="space-y-2" role="status" aria-label="Loading moderation actions">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
        </div>
      ) : null}

      {data && data.content.length === 0 && !loading ? (
        <EmptyState title="No moderation actions." description="Actions appear here as moderators work." />
      ) : null}

      {data && data.content.length > 0 ? (
        <>
          <div className="hidden tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Moderation actions, newest first</caption>
              <thead>
                <tr className="border-b border-border bg-surface-muted">
                  <th scope="col" className="px-3 py-2">When</th>
                  <th scope="col" className="px-3 py-2">Moderator</th>
                  <th scope="col" className="px-3 py-2">Action</th>
                  <th scope="col" className="px-3 py-2">Target</th>
                  <th scope="col" className="px-3 py-2">Reason</th>
                  <th scope="col" className="px-3 py-2">Notes</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((action) => (
                  <tr key={action.id} className="border-b border-border align-top">
                    <td className="px-3 py-2 whitespace-nowrap">{formatDateTime(action.createdAt)}</td>
                    <td className="px-3 py-2">{action.actorDisplayName}</td>
                    <td className="px-3 py-2">{ACTION_LABELS[action.action] ?? action.action}</td>
                    <td className="px-3 py-2">
                      <span>{TARGET_TYPE_LABELS[action.targetType] ?? action.targetType}</span>
                      <span className="mt-1 block font-mono text-xs break-all">{action.targetId}</span>
                    </td>
                    <td className="px-3 py-2">{reasonLabel(action.reasonCode)}</td>
                    <td className="px-3 py-2 break-words">{action.notes ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="grid gap-3 tablet:hidden">
            {data.content.map((action) => (
              <li key={action.id} className="rounded-md border border-border bg-surface p-4">
                <p className="font-semibold">{ACTION_LABELS[action.action] ?? action.action}</p>
                <p className="text-sm text-text-muted">{formatDateTime(action.createdAt)}</p>
                <dl className="mt-3 grid grid-cols-2 gap-2 text-sm">
                  <div>
                    <dt className="font-medium">Moderator</dt>
                    <dd>{action.actorDisplayName}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Target</dt>
                    <dd>{TARGET_TYPE_LABELS[action.targetType] ?? action.targetType}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Reason</dt>
                    <dd>{reasonLabel(action.reasonCode)}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Notes</dt>
                    <dd className="break-words">{action.notes ?? '—'}</dd>
                  </div>
                </dl>
                <p className="mt-2 font-mono text-xs break-all">{action.targetId}</p>
              </li>
            ))}
          </ul>

          <nav aria-label="Moderation history pagination" className="flex flex-wrap items-center justify-between gap-3">
            <Button
              variant="secondary"
              disabled={page === 0 || loading}
              onClick={() => setPage((value) => Math.max(0, value - 1))}
            >
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {page + 1} of {Math.max(1, totalPages)} · {data.totalElements} actions
            </p>
            <Button
              variant="secondary"
              disabled={loading || page + 1 >= totalPages}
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
