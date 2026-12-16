import { useEffect, useRef, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { Skeleton } from '../../components/ui/Skeleton';
import { ErrorSummary } from '../../components/feedback/ErrorSummary';
import { isApiError } from '../../lib/errors';
import { ModerationActionDialog, type ModerationActionInput, type ModerationActionKind } from './ModerationActionDialog';
import { ModerationBadge } from './ModerationBadge';
import { moderationApi } from './moderationApi';
import {
  ACCOUNT_STATUS_LABELS,
  LISTING_STATUS_LABELS,
  REASON_LABELS,
  formatDateTime,
  reasonLabel,
  type ReportSummary,
} from './moderationTypes';

const HIDEABLE_LISTING_STATUSES = ['ACTIVE', 'SOLD', 'EXPIRED'];

/**
 * Report review `/moderation/reports/:id` (AC-117, AC-118, AC-163, AC-222). Every destructive action
 * opens a confirmation dialog that names the target and the consequence.
 */
export function ReportReviewPage() {
  const { id } = useParams<{ id: string }>();
  const [report, setReport] = useState<ReportSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [kind, setKind] = useState<ModerationActionKind | null>(null);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState<unknown>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [mobileActionsOpen, setMobileActionsOpen] = useState(false);
  const [listingStatus, setListingStatus] = useState<string | null>(null);
  const [sellerStatus, setSellerStatus] = useState<string | null>(null);
  const successRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadError(null);
    moderationApi
      .getReport(id)
      .then((result) => {
        if (!cancelled) {
          setReport(result);
          setListingStatus(result.listingStatus);
          setSellerStatus(result.sellerStatus);
        }
      })
      .catch((reason: unknown) => {
        if (!cancelled) {
          setReport(null);
          setLoadError(reason);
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
  }, [id, reload]);

  useEffect(() => {
    if (success) {
      successRef.current?.focus();
    }
  }, [success]);

  function closeDialog() {
    setKind(null);
    setActionError(null);
  }

  async function run(input: ModerationActionInput) {
    if (!report || !kind) {
      return;
    }
    setBusy(true);
    setActionError(null);
    try {
      if (kind === 'HIDE_LISTING') {
        const result = await moderationApi.hideListing(report.listingId, {
          reasonCode: input.reasonCode ?? 'OTHER',
          notes: input.notes,
        });
        setListingStatus(result.status);
        setSuccess(`Listing “${report.listingTitle}” is now ${LISTING_STATUS_LABELS[result.status] ?? result.status}.`);
      } else if (kind === 'RESTORE_LISTING') {
        const result = await moderationApi.restoreListing(report.listingId, { notes: input.notes });
        setListingStatus(result.status);
        setSuccess(`Listing “${report.listingTitle}” is now ${LISTING_STATUS_LABELS[result.status] ?? result.status}.`);
      } else if (kind === 'SUSPEND_USER') {
        const result = await moderationApi.suspendUser(report.sellerId, {
          reasonCode: input.reasonCode ?? 'OTHER',
          notes: input.notes,
        });
        setSellerStatus(result.status);
        setSuccess(`Account ${report.sellerDisplayName} is now ${ACCOUNT_STATUS_LABELS[result.status] ?? result.status}.`);
      } else if (kind === 'UNSUSPEND_USER') {
        const result = await moderationApi.unsuspendUser(report.sellerId, { notes: input.notes });
        setSellerStatus(result.status);
        setSuccess(`Account ${report.sellerDisplayName} is now ${ACCOUNT_STATUS_LABELS[result.status] ?? result.status}.`);
      } else if (kind === 'RESOLVE_ACTIONED' || kind === 'DISMISS_REPORT') {
        const outcome = kind === 'RESOLVE_ACTIONED' ? 'ACTIONED' : 'DISMISSED';
        const updated = await moderationApi.resolveReport(report.id, { outcome, notes: input.notes });
        setReport(updated);
        setSuccess(
          outcome === 'ACTIONED'
            ? 'Report resolved as actioned and removed from the open queue.'
            : 'Report dismissed and removed from the open queue.',
        );
      }
      setKind(null);
      setActionError(null);
    } catch (reason: unknown) {
      setActionError(reason);
    } finally {
      setBusy(false);
    }
  }

  const currentListingStatus = listingStatus ?? report?.listingStatus ?? null;
  const currentSellerStatus = sellerStatus;
  const reportOpen = report?.status === 'OPEN';
  const notFound = isApiError(loadError) && loadError.status === 404;

  function actionButtons(className?: string) {
    return (
      <>
        {currentListingStatus && HIDEABLE_LISTING_STATUSES.includes(currentListingStatus) ? (
          <Button variant="danger" className={className} onClick={() => setKind('HIDE_LISTING')}>
            Hide listing
          </Button>
        ) : null}
        {currentListingStatus === 'SUSPENDED' ? (
          <Button variant="secondary" className={className} onClick={() => setKind('RESTORE_LISTING')}>
            Restore listing
          </Button>
        ) : null}
        {currentSellerStatus === 'SUSPENDED' ? (
          <Button variant="secondary" className={className} onClick={() => setKind('UNSUSPEND_USER')}>
            Unsuspend user
          </Button>
        ) : currentSellerStatus === 'ACTIVE' ? (
          <Button variant="danger" className={className} onClick={() => setKind('SUSPEND_USER')}>
            Suspend user
          </Button>
        ) : null}
        {reportOpen ? (
          <>
            <Button variant="primary" className={className} onClick={() => setKind('RESOLVE_ACTIONED')}>
              Resolve as actioned
            </Button>
            <Button variant="secondary" className={className} onClick={() => setKind('DISMISS_REPORT')}>
              Dismiss report
            </Button>
          </>
        ) : null}
      </>
    );
  }

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <p className="text-sm">
          <AppLink to="/moderation" className="font-medium text-primary underline underline-offset-2">
            Back to the moderation queue
          </AppLink>
        </p>
        <h1>Report review</h1>
        <p className="text-text-muted">Review the report, then hide content, suspend the account or resolve it.</p>
      </header>

      {success ? (
        <div ref={successRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert variant="success" title="Action completed">
            {success}
          </Alert>
        </div>
      ) : null}

      {loading && !report ? (
        <div className="space-y-2" role="status" aria-label="Loading report">
          <Skeleton className="h-6 w-1/3" />
          <Skeleton className="h-40 w-full" />
        </div>
      ) : null}

      {!loading && loadError ? (
        <div className="space-y-3">
          <ErrorSummary
            title={notFound ? 'This report is not available' : 'The report could not be loaded'}
            message={isApiError(loadError) ? loadError.message : 'Try again.'}
            correlationId={isApiError(loadError) ? loadError.correlationId : undefined}
          />
          {!notFound ? (
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          ) : null}
        </div>
      ) : null}

      {report ? (
        <>
          <div className="grid gap-4 desktop:grid-cols-2">
            <section
              aria-labelledby="report-summary-heading"
              className="rounded-md border border-border bg-surface p-4"
            >
              <h2 id="report-summary-heading" className="text-xl">
                Report
              </h2>
              <dl className="mt-3 grid gap-2 text-sm">
                <div className="flex flex-wrap items-center gap-2">
                  <dt className="font-medium">Reference:</dt>
                  <dd className="font-mono text-xs">{report.id}</dd>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <dt className="font-medium">Status:</dt>
                  <dd>
                    <ModerationBadge value={report.status} />
                  </dd>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <dt className="font-medium">Reason:</dt>
                  <dd>{REASON_LABELS[report.reasonCode] ?? reasonLabel(report.reasonCode)}</dd>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <dt className="font-medium">Reported by:</dt>
                  <dd>{report.reporterDisplayName}</dd>
                </div>
                <div className="flex flex-wrap items-center gap-2">
                  <dt className="font-medium">Reported:</dt>
                  <dd>{formatDateTime(report.createdAt)}</dd>
                </div>
                {report.details ? (
                  <div>
                    <dt className="font-medium">Details</dt>
                    <dd className="mt-1 whitespace-pre-wrap break-words">{report.details}</dd>
                  </div>
                ) : null}
                {report.resolvedAt ? (
                  <div className="flex flex-wrap items-center gap-2">
                    <dt className="font-medium">Resolved:</dt>
                    <dd>{formatDateTime(report.resolvedAt)}</dd>
                  </div>
                ) : null}
              </dl>
            </section>

            <section
              aria-labelledby="report-target-heading"
              className="rounded-md border border-border bg-surface p-4"
            >
              <h2 id="report-target-heading" className="text-xl">
                Target
              </h2>
              <dl className="mt-3 grid gap-2 text-sm">
                <div>
                  <dt className="font-medium">Listing</dt>
                  <dd className="mt-1 flex flex-wrap items-center gap-2">
                    <span>{report.listingTitle}</span>
                    {currentListingStatus ? (
                      <ModerationBadge value={currentListingStatus} kind="listing" />
                    ) : null}
                  </dd>
                </div>
                <div>
                  <dt className="font-medium">Seller</dt>
                  <dd className="mt-1 flex flex-wrap items-center gap-2">
                    <span>{report.sellerDisplayName}</span>
                    {currentSellerStatus ? (
                      <ModerationBadge value={currentSellerStatus} kind="account" />
                    ) : null}
                  </dd>
                </div>
              </dl>
            </section>
          </div>

          <section aria-labelledby="report-actions-heading" className="space-y-3">
            <h2 id="report-actions-heading" className="text-xl">
              Actions
            </h2>
            <div className="hidden flex-wrap gap-3 tablet:flex">{actionButtons()}</div>
            <div className="tablet:hidden">
              <Button
                variant="secondary"
                aria-expanded={mobileActionsOpen}
                aria-controls="moderation-actions-menu"
                onClick={() => setMobileActionsOpen((value) => !value)}
              >
                Moderation actions
              </Button>
              {mobileActionsOpen ? (
                <div id="moderation-actions-menu" className="mt-3 flex flex-col gap-2">
                  {actionButtons('w-full')}
                </div>
              ) : null}
            </div>
            {!reportOpen ? (
              <p className="text-sm text-text-muted">
                This report is resolved and cannot be reopened. Another moderator cannot change the outcome.
              </p>
            ) : null}
          </section>
        </>
      ) : null}

      <ModerationActionDialog
        kind={kind}
        targetName={
          kind === 'SUSPEND_USER' || kind === 'UNSUSPEND_USER'
            ? (report?.sellerDisplayName ?? 'this account')
            : (report?.listingTitle ?? 'this listing')
        }
        busy={busy}
        error={actionError}
        onCancel={closeDialog}
        onConfirm={(input) => void run(input)}
      />
    </section>
  );
}
