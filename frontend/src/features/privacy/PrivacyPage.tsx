import { useCallback, useEffect, useRef, useState } from 'react';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { useToast } from '../../components/feedback/Toast';
import { useAuth } from '../../lib/auth';
import { isApiError } from '../../lib/errors';
import { focusMainHeading } from '../../lib/focus';
import { authApi, type ProfileView } from '../auth/authApi';
import { ErasureDialog } from './ErasureDialog';
import { privacyApi, type PrivacyRequestView } from './privacyApi';

function formatDateTime(value: string | null): string {
  if (!value) {
    return '—';
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(value));
}

function formatDate(value: string | null): string {
  if (!value) {
    return '—';
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium' }).format(new Date(value));
}

function latestOf(requests: PrivacyRequestView[], type: 'EXPORT' | 'ERASURE'): PrivacyRequestView | null {
  return (
    requests
      .filter((request) => request.type === type)
      .sort((left, right) => Date.parse(right.requestedAt) - Date.parse(left.requestedAt))[0] ?? null
  );
}

function errorMessage(error: unknown, fallback: string): string {
  return isApiError(error) ? error.message : fallback;
}

export function PrivacyPage() {
  const { user, session, updateUser, signOut } = useAuth();
  const { showToast } = useToast();
  const initialFocusDone = useRef(false);
  const actionErrorRef = useRef<HTMLDivElement>(null);
  const [profile, setProfile] = useState<ProfileView | null>(null);
  const [requests, setRequests] = useState<PrivacyRequestView[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [pendingDeletion, setPendingDeletion] = useState(user?.status === 'PENDING_DELETION');
  const [graceEndsAt, setGraceEndsAt] = useState<string | null>(session?.privacy?.graceEndsAt ?? null);
  const [deferral, setDeferral] = useState<{ reason: string | null; until: string | null }>({
    reason: session?.privacy?.deferralReason ?? null,
    until: session?.privacy?.deferredUntil ?? null,
  });
  const [actionError, setActionError] = useState<{ title: string; message: string } | null>(null);
  const [announcement, setAnnouncement] = useState('');
  const [exportBusy, setExportBusy] = useState(false);
  const [downloadBusy, setDownloadBusy] = useState(false);
  const [cancelBusy, setCancelBusy] = useState(false);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [erasureBusy, setErasureBusy] = useState(false);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    if (pendingDeletion) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadError(null);
    Promise.all([authApi.profile(), privacyApi.listMine()])
      .then(([view, list]) => {
        if (!cancelled) {
          setProfile(view);
          setRequests(list);
          const erasure = latestOf(list, 'ERASURE');
          setGraceEndsAt(erasure?.graceEndsAt ?? null);
        }
      })
      .catch((error: unknown) => {
        if (cancelled) {
          return;
        }
        if (isApiError(error) && error.code === 'MARKETPLACE_ACCOUNT_PENDING_DELETION') {
          setPendingDeletion(true);
          return;
        }
        setLoadError(errorMessage(error, 'Your privacy settings could not be loaded. Try again.'));
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [pendingDeletion, reload]);

  useEffect(() => {
    if (!loading && !initialFocusDone.current) {
      initialFocusDone.current = true;
      focusMainHeading();
    }
  }, [loading]);

  useEffect(() => {
    if (actionError) {
      actionErrorRef.current?.scrollIntoView({ block: 'center' });
      actionErrorRef.current?.focus();
    }
  }, [actionError]);

  const latestExport = latestOf(requests, 'EXPORT');
  const latestErasure = latestOf(requests, 'ERASURE');
  const exportPending = latestExport?.status === 'REQUESTED';

  const markPending = useCallback(
    (grace: string | null, reason: string | null, until: string | null) => {
      setPendingDeletion(true);
      setGraceEndsAt(grace);
      setDeferral({ reason, until });
      if (user) {
        updateUser({
          id: user.id,
          email: user.email ?? '',
          displayName: user.displayName,
          roles: user.roles,
          status: 'PENDING_DELETION',
        });
      }
    },
    [updateUser, user],
  );

  async function requestExport() {
    setActionError(null);
    setAnnouncement('');
    setExportBusy(true);
    try {
      await privacyApi.requestExport();
      setAnnouncement('Export requested. Your download will be available for 24 hours.');
      showToast({
        title: 'Export requested',
        description: 'Your download link is valid for 24 hours.',
        variant: 'success',
      });
      setReload((value) => value + 1);
    } catch (error) {
      if (isApiError(error) && error.code === 'MARKETPLACE_EXPORT_THROTTLED') {
        setActionError({ title: 'Export limit reached', message: error.message });
      } else {
        setActionError({
          title: 'Export could not be requested',
          message: errorMessage(error, 'Your export could not be requested. Try again.'),
        });
      }
    } finally {
      setExportBusy(false);
    }
  }

  async function downloadExport(requestId: string) {
    setActionError(null);
    setDownloadBusy(true);
    try {
      const blob = await privacyApi.downloadExport(requestId);
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement('a');
      anchor.href = url;
      anchor.download = `privacy-export-${requestId}.zip`;
      document.body.append(anchor);
      anchor.click();
      anchor.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 0);
      setAnnouncement('Your data export download has started.');
    } catch (error) {
      if (isApiError(error) && error.status === 410) {
        setActionError({
          title: 'Download link expired',
          message: 'This download link has expired. Request a new export.',
        });
      } else if (isApiError(error) && error.status === 404) {
        setActionError({ title: 'Export not available', message: 'This export is no longer available.' });
      } else {
        setActionError({
          title: 'Download failed',
          message: errorMessage(error, 'The export could not be downloaded. Try again.'),
        });
      }
    } finally {
      setDownloadBusy(false);
    }
  }

  async function confirmErasure() {
    setActionError(null);
    setAnnouncement('');
    setErasureBusy(true);
    try {
      const result = await privacyApi.requestErasure();
      setDialogOpen(false);
      markPending(result.graceEndsAt, result.deferralReason, result.deferredUntil);
      const deferred = result.status === 'DEFERRED';
      setAnnouncement(
        deferred
          ? 'Account deletion requested. Anonymization is deferred until your open order or auction is resolved.'
          : 'Account deletion requested. Your account is in a 30-day grace period and can be restored.',
      );
      showToast({
        title: 'Deletion requested',
        description: deferred
          ? 'Anonymization waits for your open order or auction.'
          : 'Your account enters a 30-day grace period.',
        variant: 'success',
      });
    } catch (error) {
      if (isApiError(error) && error.code === 'MARKETPLACE_LAST_ADMIN') {
        setActionError({
          title: 'Deletion not available',
          message: 'The last admin cannot delete their account. Add another admin first.',
        });
      } else if (isApiError(error) && error.status === 409) {
        setActionError({ title: 'Deletion already pending', message: error.message });
      } else {
        setActionError({
          title: 'Deletion could not be requested',
          message: errorMessage(error, 'Your deletion request could not be created. Try again.'),
        });
      }
      setDialogOpen(false);
    } finally {
      setErasureBusy(false);
    }
  }

  async function cancelDeletion() {
    setActionError(null);
    setAnnouncement('');
    setCancelBusy(true);
    try {
      await privacyApi.cancelErasure();
      signOut('/login', {
        title: 'Account deletion cancelled',
        description: 'Sign in again to continue.',
      });
    } catch (error) {
      if (isApiError(error) && error.status === 409) {
        setActionError({
          title: 'Deletion can no longer be cancelled',
          message: 'The 30-day grace period has ended. Contact support if you need help.',
        });
      } else {
        setActionError({
          title: 'Deletion could not be cancelled',
          message: errorMessage(error, 'Your deletion request could not be cancelled. Try again.'),
        });
      }
    } finally {
      setCancelBusy(false);
    }
  }

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Privacy</h1>
        <p className="text-text-muted">
          Review the consent you have given, export your personal data, or delete your account.
        </p>
      </header>

      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>

      {actionError ? (
        <div ref={actionErrorRef} tabIndex={-1} className="focus-ring rounded-md">
          <Alert variant="danger" title={actionError.title}>
            {actionError.message}
          </Alert>
        </div>
      ) : null}

      {loading ? (
        <div className="space-y-3">
          <Skeleton className="h-10 w-52" label="Loading privacy settings" />
          <Skeleton className="h-32 w-full" />
          <Skeleton className="h-32 w-full" />
        </div>
      ) : null}

      {loadError ? (
        <Alert variant="danger" title="Privacy settings unavailable">
          {loadError}
        </Alert>
      ) : null}

      {!loading && !loadError ? (
        <>
          <div className="grid gap-6 lg:grid-cols-2">
            <section
              aria-labelledby="consent-heading"
            className="space-y-3 rounded-md border border-border bg-surface p-4"
          >
            <h2 id="consent-heading">Consent history</h2>
            <p className="text-sm text-text-muted">
              Consent records include the document version, when you granted it and when it was withdrawn.
            </p>
            {pendingDeletion ? (
              <p className="text-sm text-text-muted">Consent history is unavailable while deletion is pending.</p>
            ) : profile && profile.consents.length > 0 ? (
              <>
                <div className="hidden tablet:block">
                  <table className="w-full border-collapse text-left text-sm" aria-label="Consent history">
                    <caption className="sr-only">Consent history with document versions and dates</caption>
                    <thead>
                      <tr className="border-b border-border">
                        <th scope="col" className="py-2 pr-3 font-semibold">Consent</th>
                        <th scope="col" className="py-2 pr-3 font-semibold">Version</th>
                        <th scope="col" className="py-2 pr-3 font-semibold">Granted</th>
                        <th scope="col" className="py-2 font-semibold">Withdrawn</th>
                      </tr>
                    </thead>
                    <tbody>
                      {profile.consents.map((consent) => (
                        <tr
                          key={`${consent.type}-${consent.grantedAt}`}
                          className="border-b border-border last:border-0"
                        >
                          <th scope="row" className="py-2 pr-3 font-medium">{consent.type}</th>
                          <td className="py-2 pr-3">{consent.documentVersion}</td>
                          <td className="py-2 pr-3">{formatDateTime(consent.grantedAt)}</td>
                          <td className="py-2">{consent.revokedAt ? formatDateTime(consent.revokedAt) : 'Active'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <ul className="space-y-3 tablet:hidden" aria-label="Consent history cards">
                  {profile.consents.map((consent) => (
                    <li
                      key={`${consent.type}-card-${consent.grantedAt}`}
                      className="rounded-sm border border-border p-3 text-sm"
                    >
                      <p className="font-semibold">{consent.type}</p>
                      <p>Version {consent.documentVersion}</p>
                      <p>Granted {formatDateTime(consent.grantedAt)}</p>
                      <p>{consent.revokedAt ? `Withdrawn ${formatDateTime(consent.revokedAt)}` : 'Active'}</p>
                    </li>
                  ))}
                </ul>
              </>
            ) : (
              <EmptyState title="No consent records" description="Consent you give will appear here." />
            )}
          </section>

          <section
            aria-labelledby="export-heading"
            className="space-y-3 rounded-md border border-border bg-surface p-4"
          >
            <h2 id="export-heading">Export your data</h2>
            <p className="text-sm text-text-muted">
              Download a ZIP archive with your profile, consents, listings, orders, messages and other data we hold
              about you. The download link is valid for 24 hours.
            </p>
            {pendingDeletion ? (
              <p className="text-sm text-text-muted">Exports are unavailable while deletion is pending.</p>
            ) : (
              <>
                <Button busy={exportBusy} disabled={exportPending} onClick={() => void requestExport()}>
                  {exportPending ? 'Export requested' : 'Request export'}
                </Button>
                {exportPending ? <p className="text-sm text-text-muted">Your export is being prepared.</p> : null}
                {latestExport ? (
                  <div className="space-y-2 rounded-sm border border-border p-3 text-sm">
                    <p className="font-semibold">Latest export: {latestExport.status}</p>
                    <p>Requested {formatDateTime(latestExport.requestedAt)}</p>
                    {latestExport.completedAt ? <p>Completed {formatDateTime(latestExport.completedAt)}</p> : null}
                    {latestExport.downloadAvailable ? (
                      <Button
                        variant="secondary"
                        busy={downloadBusy}
                        onClick={() => void downloadExport(latestExport.requestId)}
                      >
                        Download export
                      </Button>
                    ) : null}
                    {latestExport.downloadExpired ? (
                      <p>This download link has expired. Request a new export.</p>
                    ) : null}
                    {latestExport.downloadExpiresAt && latestExport.downloadAvailable ? (
                      <p className="text-text-muted">
                        Download expires {formatDateTime(latestExport.downloadExpiresAt)}.
                      </p>
                    ) : null}
                  </div>
                ) : (
                  <p className="text-sm text-text-muted">You have not requested an export yet.</p>
                )}
              </>
            )}
            </section>
          </div>

          <section
            aria-labelledby="erasure-heading"
            className="space-y-3 rounded-md border border-danger bg-danger-surface p-4"
          >
            <h2 id="erasure-heading">Delete your account</h2>
            <p className="text-sm">
              Your account enters a 30-day grace period. You can cancel during that time. After 30 days your personal
              data is anonymized.
            </p>
            {pendingDeletion ? (
              <div className="space-y-3">
                <Alert
                  variant="warning"
                  title={deferral.reason ? 'Account deletion deferred' : 'Account deletion pending'}
                >
                  {deferral.reason ? (
                    <>
                      Anonymization is deferred because {deferralReasonText(deferral.reason)}.
                      {deferral.until ? ` The latest deferral ends ${formatDateTime(deferral.until)}.` : ''}
                      {graceEndsAt ? ` Your grace period ends ${formatDate(graceEndsAt)}.` : ''} You can cancel the
                      deletion to keep your account.
                    </>
                  ) : graceEndsAt ? (
                    `Your account is scheduled for anonymization after ${formatDate(graceEndsAt)}. You can cancel during the grace period.`
                  ) : (
                    'Your account is in the deletion grace period. You can cancel the deletion to keep your account.'
                  )}
                </Alert>
                <Button variant="secondary" busy={cancelBusy} onClick={() => void cancelDeletion()}>
                  Cancel deletion
                </Button>
              </div>
            ) : latestErasure && latestErasure.status === 'CANCELLED' ? (
              <div className="space-y-3">
                <p className="text-sm">Latest deletion request: CANCELLED.</p>
                <Button variant="danger" onClick={() => setDialogOpen(true)}>
                  Request account deletion
                </Button>
              </div>
            ) : latestErasure && latestErasure.status === 'COMPLETED' ? (
              <p className="text-sm">Latest deletion request: COMPLETED.</p>
            ) : (
              <Button variant="danger" onClick={() => setDialogOpen(true)}>
                Request account deletion
              </Button>
            )}
          </section>
        </>
      ) : null}

      <ErasureDialog
        open={dialogOpen}
        busy={erasureBusy}
        onOpenChange={setDialogOpen}
        onConfirm={() => void confirmErasure()}
      />
    </section>
  );
}

function deferralReasonText(reason: string): string {
  switch (reason) {
    case 'PAID_ORDER':
      return 'you have a paid order in progress';
    case 'OPEN_AUCTION':
      return 'you have an open auction';
    case 'PAID_ORDER_AND_OPEN_AUCTION':
      return 'you have a paid order in progress and an open auction';
    default:
      return 'an open order or auction exists';
  }
}
