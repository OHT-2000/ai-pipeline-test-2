import { useEffect, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';
import { EmptyState } from '../../components/ui/EmptyState';
import { Skeleton } from '../../components/ui/Skeleton';
import { NoAccessPage } from '../../components/pages/NoAccessPage';
import { useToast } from '../../components/feedback/Toast';
import { cn } from '../../lib/cn';
import { isApiError } from '../../lib/errors';
import { bannersApi } from './bannersApi';
import type { BannerAdminView, BannerPage } from './bannerTypes';
import { formatDateTime } from './bannerFormat';
import { slotLabel } from './BannerPreview';

const PAGE_SIZE = 20;

function statusLabel(banner: BannerAdminView): string {
  if (banner.deleted) {
    return 'Deleted';
  }
  return banner.active ? 'Active' : 'Inactive';
}

function statusClasses(banner: BannerAdminView): string {
  if (banner.deleted) {
    return 'border-danger text-danger';
  }
  return banner.active ? 'border-success text-success' : 'border-border text-text-muted';
}

export function BannerListPage() {
  const location = useLocation();
  const { showToast } = useToast();
  const [activeFilter, setActiveFilter] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<BannerPage | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);
  const [pendingDelete, setPendingDelete] = useState<BannerAdminView | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [actionError, setActionError] = useState<unknown>(null);

  const flash = (location.state as { flash?: string } | null)?.flash;

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    bannersApi
      .adminList(activeFilter, page, PAGE_SIZE)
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
  }, [activeFilter, page, reload]);

  async function confirmDelete() {
    if (!pendingDelete || deleting) {
      return;
    }
    setDeleting(true);
    setActionError(null);
    try {
      await bannersApi.remove(pendingDelete.id);
      showToast({ title: 'Banner deleted', description: pendingDelete.title, variant: 'success' });
      setPendingDelete(null);
      setReload((value) => value + 1);
    } catch (reason: unknown) {
      setActionError(reason);
      setPendingDelete(null);
    } finally {
      setDeleting(false);
    }
  }

  if (isApiError(error) && error.status === 403) {
    return <NoAccessPage />;
  }

  const banners = data?.content ?? [];
  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-2xl">Banners</h1>
          <p className="mt-1 text-sm text-text-muted">
            Create and schedule marketing banners for the home, catalog and listing detail slots.
          </p>
        </div>
        <AppLink
          to="/admin/banners/new"
          className="focus-ring inline-flex min-h-control items-center justify-center rounded-sm bg-primary px-4 py-2 text-sm font-medium text-on-primary hover:bg-primary-hover"
        >
          New banner
        </AppLink>
      </div>

      {flash ? (
        <Alert variant="success" title="Saved">
          {flash}
        </Alert>
      ) : null}

      {actionError ? (
        <Alert variant="danger" title="Banner action failed">
          {isApiError(actionError) ? actionError.message : 'Try again.'}
        </Alert>
      ) : null}

      <div className="flex flex-wrap items-end gap-3">
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">Status</span>
          <select
            value={activeFilter}
            className="min-h-control rounded-sm border border-border-control bg-surface px-3 py-2 text-base text-text focus-ring"
            onChange={(event) => {
              setActiveFilter(event.target.value);
              setPage(0);
            }}
          >
            <option value="">All banners</option>
            <option value="true">Active</option>
            <option value="false">Inactive</option>
          </select>
        </label>
      </div>

      {error ? (
        <Alert
          variant="danger"
          title="Banners unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'The banner list could not be loaded.'}
        </Alert>
      ) : loading ? (
        <div className="space-y-3">
          <Skeleton className="h-12 w-full" label="Loading banners" />
          <Skeleton className="h-24 w-full" />
        </div>
      ) : banners.length === 0 ? (
        <EmptyState
          title="No banners yet"
          description="Create a banner and schedule it for a public slot."
          action={
            <AppLink
              to="/admin/banners/new"
              className="focus-ring inline-flex min-h-control items-center rounded-sm bg-primary px-4 py-2 text-sm font-medium text-on-primary"
            >
              New banner
            </AppLink>
          }
        />
      ) : (
        <>
          <div className="hidden overflow-x-auto rounded-md border border-border tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Marketing banners</caption>
              <thead className="bg-surface-muted text-xs uppercase tracking-wide text-text-muted">
                <tr>
                  <th scope="col" className="px-3 py-2">Banner</th>
                  <th scope="col" className="px-3 py-2">Slot</th>
                  <th scope="col" className="px-3 py-2">Window</th>
                  <th scope="col" className="px-3 py-2">Status</th>
                  <th scope="col" className="px-3 py-2">Priority</th>
                  <th scope="col" className="px-3 py-2">Click cap</th>
                  <th scope="col" className="px-3 py-2">Actions</th>
                </tr>
              </thead>
              <tbody>
                {banners.map((banner) => (
                  <tr key={banner.id} className="border-t border-border align-top">
                    <td className="px-3 py-3">
                      <div className="flex items-center gap-3">
                        <img
                          src={banner.imageUrl}
                          alt=""
                          className="h-12 w-20 shrink-0 rounded-sm border border-border object-cover"
                        />
                        <div className="min-w-0">
                          <p className="font-medium">{banner.title}</p>
                          <p className="truncate text-xs text-text-muted">{banner.altText}</p>
                        </div>
                      </div>
                    </td>
                    <td className="px-3 py-3">{slotLabel(banner.slot)}</td>
                    <td className="px-3 py-3 text-text-muted">
                      {formatDateTime(banner.startsAt)} – {formatDateTime(banner.endsAt)}
                    </td>
                    <td className="px-3 py-3">
                      <span
                        className={cn(
                          'rounded-full border px-2 py-0.5 text-xs font-medium',
                          statusClasses(banner),
                        )}
                      >
                        {statusLabel(banner)}
                      </span>
                    </td>
                    <td className="px-3 py-3">{banner.priority}</td>
                    <td className="px-3 py-3">{banner.maxClicks ?? 'No cap'}</td>
                    <td className="px-3 py-3">
                      <div className="flex flex-wrap gap-2">
                        {banner.deleted ? null : (
                          <AppLink
                            to={`/admin/banners/${banner.id}/edit`}
                            className="inline-flex min-h-control items-center font-medium text-primary underline underline-offset-2"
                          >
                            Edit
                          </AppLink>
                        )}
                        <AppLink
                          to={`/admin/banners/${banner.id}/stats`}
                          className="inline-flex min-h-control items-center font-medium text-primary underline underline-offset-2"
                        >
                          Statistics
                        </AppLink>
                        {banner.deleted ? null : (
                          <button
                            type="button"
                            className="focus-ring inline-flex min-h-control items-center rounded-sm font-medium text-danger underline underline-offset-2"
                            onClick={() => setPendingDelete(banner)}
                          >
                            Delete
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          <div className="space-y-3 tablet:hidden">
            {banners.map((banner) => (
              <article key={banner.id} className="space-y-3 rounded-md border border-border bg-surface p-4">
                <div className="flex gap-3">
                  <img
                    src={banner.imageUrl}
                    alt=""
                    className="h-16 w-24 shrink-0 rounded-sm border border-border object-cover"
                  />
                  <div className="min-w-0 space-y-1">
                    <p className="font-semibold">{banner.title}</p>
                    <p className="text-sm text-text-muted">{slotLabel(banner.slot)}</p>
                    <span
                      className={cn(
                        'inline-block rounded-full border px-2 py-0.5 text-xs font-medium',
                        statusClasses(banner),
                      )}
                    >
                      {statusLabel(banner)}
                    </span>
                  </div>
                </div>
                <dl className="grid grid-cols-2 gap-2 text-sm">
                  <div>
                    <dt className="font-medium">Window</dt>
                    <dd className="text-text-muted">
                      {formatDateTime(banner.startsAt)} – {formatDateTime(banner.endsAt)}
                    </dd>
                  </div>
                  <div>
                    <dt className="font-medium">Priority</dt>
                    <dd className="text-text-muted">{banner.priority}</dd>
                  </div>
                  <div>
                    <dt className="font-medium">Click cap</dt>
                    <dd className="text-text-muted">{banner.maxClicks ?? 'No cap'}</dd>
                  </div>
                </dl>
                <div className="flex flex-wrap gap-3 text-sm">
                  {banner.deleted ? null : (
                    <AppLink
                      to={`/admin/banners/${banner.id}/edit`}
                      className="inline-flex min-h-control items-center font-medium text-primary underline underline-offset-2"
                    >
                      Edit
                    </AppLink>
                  )}
                  <AppLink
                    to={`/admin/banners/${banner.id}/stats`}
                    className="inline-flex min-h-control items-center font-medium text-primary underline underline-offset-2"
                  >
                    Statistics
                  </AppLink>
                  {banner.deleted ? null : (
                    <button
                      type="button"
                      className="focus-ring inline-flex min-h-control items-center rounded-sm font-medium text-danger underline underline-offset-2"
                      onClick={() => setPendingDelete(banner)}
                    >
                      Delete
                    </button>
                  )}
                </div>
              </article>
            ))}
          </div>

          {totalPages > 1 ? (
            <nav aria-label="Banner pages" className="flex items-center justify-between gap-3">
              <Button
                variant="secondary"
                disabled={page <= 0}
                onClick={() => setPage((value) => Math.max(0, value - 1))}
              >
                Previous
              </Button>
              <p className="text-sm text-text-muted">
                Page {page + 1} of {totalPages}
              </p>
              <Button
                variant="secondary"
                disabled={page + 1 >= totalPages}
                onClick={() => setPage((value) => value + 1)}
              >
                Next
              </Button>
            </nav>
          ) : null}
        </>
      )}

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
          }
        }}
        title="Delete banner?"
        description={
          pendingDelete
            ? `“${pendingDelete.title}” stops serving immediately. Its statistics remain available.`
            : ''
        }
        confirmLabel="Delete banner"
        destructive
        busy={deleting}
        onConfirm={() => void confirmDelete()}
      />
    </section>
  );
}
