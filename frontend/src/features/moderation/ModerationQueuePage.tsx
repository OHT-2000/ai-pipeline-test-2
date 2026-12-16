import { useEffect, useState } from 'react';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { isApiError } from '../../lib/errors';
import { ModerationBadge } from './ModerationBadge';
import { moderationApi } from './moderationApi';
import {
  formatAge,
  reasonLabel,
  REPORT_STATUS_LABELS,
  type ReportPage,
  type ReportSummary,
} from './moderationTypes';

const STATUS_FILTERS = ['OPEN', 'ACTIONED', 'DISMISSED'] as const;

const EMPTY_COPY: Record<string, string> = {
  OPEN: 'No open reports.',
  ACTIONED: 'No actioned reports.',
  DISMISSED: 'No dismissed reports.',
};

function reportReference(report: ReportSummary): string {
  return report.id.slice(0, 8);
}

/**
 * Moderation queue `/moderation` (FR-1002, AC-117, AC-163). Open reports are listed oldest first with
 * pagination; the table collapses to cards below 768 px.
 */
export function ModerationQueuePage() {
  const [status, setStatus] = useState<string>('OPEN');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ReportPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    moderationApi
      .listReports({ status, page, size: 20 })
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
  }, [status, page, reload]);

  const totalPages = data?.totalPages ?? 0;
  const caption =
    status === 'OPEN' ? 'Open reports, oldest first' : `${REPORT_STATUS_LABELS[status] ?? status} reports`;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Moderation</h1>
        <p className="text-text-muted">
          Review reported listings, take content down and record every decision. Reports are worked
          oldest first.
        </p>
        <p className="text-sm">
          <AppLink to="/moderation/actions" className="font-medium text-primary underline underline-offset-2">
            Moderation history
          </AppLink>
        </p>
      </header>

      <div className="flex flex-wrap items-end gap-3 rounded-md border border-border bg-surface p-4">
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Status</span>
          <select
            className="focus-ring min-h-control rounded-sm border border-border-control bg-surface px-3 text-base"
            value={status}
            onChange={(event) => {
              setStatus(event.target.value);
              setPage(0);
            }}
          >
            {STATUS_FILTERS.map((value) => (
              <option key={value} value={value}>
                {REPORT_STATUS_LABELS[value]}
              </option>
            ))}
          </select>
        </label>
      </div>

      {error ? (
        <ErrorSummary
          title="The moderation queue is unavailable"
          message={isApiError(error) ? error.message : 'The queue could not be loaded.'}
          correlationId={isApiError(error) ? error.correlationId : undefined}
        />
      ) : null}

      {loading && !data ? (
        <div className="space-y-2" role="status" aria-label="Loading reports">
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
          <Skeleton className="h-10 w-full" />
        </div>
      ) : null}

      {data && data.content.length === 0 && !loading ? (
        <EmptyState title={EMPTY_COPY[status] ?? 'No reports.'} description="Nothing to review right now." />
      ) : null}

      {data && data.content.length > 0 ? (
        <>
          <div className="hidden tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">{caption}</caption>
              <thead>
                <tr className="border-b border-border bg-surface-muted">
                  <th scope="col" className="px-3 py-2">Report</th>
                  <th scope="col" className="px-3 py-2">Listing</th>
                  <th scope="col" className="px-3 py-2">Reason</th>
                  <th scope="col" className="px-3 py-2">Reporter</th>
                  <th scope="col" className="px-3 py-2">Age</th>
                  <th scope="col" className="px-3 py-2">Status</th>
                  <th scope="col" className="px-3 py-2">Action</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((report) => (
                  <tr key={report.id} className="border-b border-border align-top">
                    <td className="px-3 py-2 font-mono text-xs">{reportReference(report)}</td>
                    <td className="px-3 py-2">
                      <span className="font-medium">{report.listingTitle}</span>
                      <span className="mt-1 block">
                        <ModerationBadge value={report.listingStatus} kind="listing" />
                      </span>
                    </td>
                    <td className="px-3 py-2">{reasonLabel(report.reasonCode)}</td>
                    <td className="px-3 py-2">{report.reporterDisplayName}</td>
                    <td className="px-3 py-2 whitespace-nowrap">{formatAge(report.createdAt)}</td>
                    <td className="px-3 py-2">
                      <ModerationBadge value={report.status} />
                    </td>
                    <td className="px-3 py-2">
                      <AppLink
                        to={`/moderation/reports/${report.id}`}
                        className="font-medium text-primary underline underline-offset-2"
                      >
                        Review report {reportReference(report)} for {report.listingTitle}
                      </AppLink>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <ul className="grid gap-3 tablet:hidden">
            {data.content.map((report) => (
              <li key={report.id} className="rounded-md border border-border bg-surface p-4">
                <div className="flex items-start justify-between gap-2">
                  <p className="font-semibold">{report.listingTitle}</p>
                  <ModerationBadge value={report.status} />
                </div>
                <dl className="mt-3 grid grid-cols-2 gap-2 text-sm">
                  <div>
                    <dt className="font-medium">Report</dt>
                    <dd className="font-mono text-xs">{reportReference(report)}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Listing</dt>
                    <dd>
                      <ModerationBadge value={report.listingStatus} kind="listing" />
                    </dd>
                  </div>
                  <div>
                    <dt className="font-medium">Reason</dt>
                    <dd>{reasonLabel(report.reasonCode)}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Reporter</dt>
                    <dd>{report.reporterDisplayName}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Age</dt>
                    <dd>{formatAge(report.createdAt)}</dd>
                  </div>
                </dl>
                <AppLink
                  to={`/moderation/reports/${report.id}`}
                  className="mt-3 inline-flex min-h-control items-center font-medium text-primary underline underline-offset-2"
                >
                  Review report {reportReference(report)} for {report.listingTitle}
                </AppLink>
              </li>
            ))}
          </ul>

          <nav aria-label="Moderation queue pagination" className="flex flex-wrap items-center justify-between gap-3">
            <Button
              variant="secondary"
              disabled={page === 0 || loading}
              onClick={() => setPage((value) => Math.max(0, value - 1))}
            >
              Previous
            </Button>
            <p className="text-sm text-text-muted">
              Page {page + 1} of {Math.max(1, totalPages)} · {data.totalElements} reports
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

      {error && !loading ? (
        <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
          Try again
        </Button>
      ) : null}
    </section>
  );
}
