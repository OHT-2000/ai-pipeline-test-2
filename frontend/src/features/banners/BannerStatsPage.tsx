import { useEffect, useState } from 'react';
import { useParams } from 'react-router-dom';
import { Alert } from '../../components/ui/Alert';
import { AppLink } from '../../components/ui/AppLink';
import { Button } from '../../components/ui/Button';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { NoAccessPage } from '../../components/pages/NoAccessPage';
import { isApiError } from '../../lib/errors';
import { bannersApi } from './bannersApi';
import type { BannerAdminView, BannerStatistic } from './bannerTypes';
import { daysAgoIsoDate, todayIsoDate } from './bannerSchema';
import { formatIsoDate } from './bannerFormat';
import { slotLabel } from './BannerPreview';

function sum(rows: BannerStatistic[], key: 'impressions' | 'clicks'): number {
  return rows.reduce((total, row) => total + row[key], 0);
}

export function BannerStatsPage() {
  const { id } = useParams<{ id: string }>();
  const [banner, setBanner] = useState<BannerAdminView | null>(null);
  const [stats, setStats] = useState<BannerStatistic[]>([]);
  const [fromInput, setFromInput] = useState(() => daysAgoIsoDate(6));
  const [toInput, setToInput] = useState(() => todayIsoDate());
  const [range, setRange] = useState(() => ({ from: daysAgoIsoDate(6), to: todayIsoDate() }));
  const [rangeError, setRangeError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    if (!id) {
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    Promise.all([bannersApi.get(id), bannersApi.stats(id, range.from, range.to)])
      .then(([loaded, rows]) => {
        if (!cancelled) {
          setBanner(loaded);
          setStats(rows);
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
  }, [id, range, reload]);

  if (isApiError(error) && error.status === 403) {
    return <NoAccessPage />;
  }

  function applyRange() {
    if (!fromInput || !toInput) {
      setRangeError('Choose both a start and end date.');
      return;
    }
    if (toInput < fromInput) {
      setRangeError('The start date must not be after the end date.');
      return;
    }
    setRangeError(null);
    setRange({ from: fromInput, to: toInput });
  }

  const notFound = isApiError(error) && error.status === 404;

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <AppLink to="/admin/banners" className="focus-ring rounded-sm">
          Back to banners
        </AppLink>
      </div>
      <div>
        <h1>Banner statistics</h1>
        {banner ? (
          <p className="mt-1 text-sm text-text-muted">
            {banner.title} · {slotLabel(banner.slot)}
          </p>
        ) : null}
      </div>

      {notFound ? (
        <Alert
          variant="warning"
          title="Banner not available"
          action={
            <AppLink to="/admin/banners" className="font-medium underline underline-offset-2">
              Back to banners
            </AppLink>
          }
        >
          This banner no longer exists. It may have been deleted.
        </Alert>
      ) : null}

      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          applyRange();
        }}
      >
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">From</span>
          <Input type="date" value={fromInput} onChange={(event) => setFromInput(event.target.value)} />
        </label>
        <label className="flex flex-col gap-1 text-sm">
          <span className="font-medium">To</span>
          <Input type="date" value={toInput} onChange={(event) => setToInput(event.target.value)} />
        </label>
        <Button type="submit">Apply range</Button>
      </form>

      {rangeError ? (
        <Alert variant="danger" title="Invalid date range">
          {rangeError}
        </Alert>
      ) : null}

      {error && !notFound ? (
        <Alert
          variant="danger"
          title="Statistics unavailable"
          action={
            <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
              Try again
            </Button>
          }
        >
          {isApiError(error) ? error.message : 'The statistics could not be loaded.'}
          {isApiError(error) && error.correlationId ? (
            <span className="mt-1 block font-mono text-xs">Correlation id: {error.correlationId}</span>
          ) : null}
        </Alert>
      ) : loading ? (
        <div className="space-y-3">
          <Skeleton className="h-12 w-full" label="Loading statistics" />
          <Skeleton className="h-32 w-full" />
        </div>
      ) : notFound ? null : (
        <>
          <p className="text-sm text-text-muted">
            Showing {range.from} to {range.to} (UTC). Days without activity are shown as zero.
          </p>

          <div className="hidden overflow-x-auto rounded-md border border-border tablet:block">
            <table className="w-full border-collapse text-left text-sm">
              <caption className="sr-only">Daily banner impressions and clicks</caption>
              <thead className="bg-surface-muted text-xs uppercase tracking-wide text-text-muted">
                <tr>
                  <th scope="col" className="px-3 py-2">Day</th>
                  <th scope="col" className="px-3 py-2 text-right">Impressions</th>
                  <th scope="col" className="px-3 py-2 text-right">Clicks</th>
                </tr>
              </thead>
              <tbody>
                {stats.map((row) => (
                  <tr key={row.date} className="border-t border-border">
                    <td className="px-3 py-2">{formatIsoDate(row.date)}</td>
                    <td className="px-3 py-2 text-right tabular-nums">{row.impressions}</td>
                    <td className="px-3 py-2 text-right tabular-nums">{row.clicks}</td>
                  </tr>
                ))}
              </tbody>
              <tfoot className="border-t border-border bg-surface-muted font-semibold">
                <tr>
                  <td className="px-3 py-2">Total</td>
                  <td className="px-3 py-2 text-right tabular-nums">{sum(stats, 'impressions')}</td>
                  <td className="px-3 py-2 text-right tabular-nums">{sum(stats, 'clicks')}</td>
                </tr>
              </tfoot>
            </table>
          </div>

          <div className="space-y-2 tablet:hidden">
            {stats.map((row) => (
              <article
                key={row.date}
                className="rounded-md border border-border bg-surface p-3"
              >
                <p className="font-medium">{formatIsoDate(row.date)}</p>
                <dl className="mt-2 grid grid-cols-2 gap-2 text-sm">
                  <div>
                    <dt className="text-text-muted">Impressions</dt>
                    <dd className="font-semibold tabular-nums">{row.impressions}</dd>
                  </div>
                  <div>
                    <dt className="text-text-muted">Clicks</dt>
                    <dd className="font-semibold tabular-nums">{row.clicks}</dd>
                  </div>
                </dl>
              </article>
            ))}
            <article className="rounded-md border border-border bg-surface-muted p-3">
              <p className="font-semibold">Total</p>
              <dl className="mt-2 grid grid-cols-2 gap-2 text-sm">
                <div>
                  <dt className="text-text-muted">Impressions</dt>
                  <dd className="font-semibold tabular-nums">{sum(stats, 'impressions')}</dd>
                </div>
                <div>
                  <dt className="text-text-muted">Clicks</dt>
                  <dd className="font-semibold tabular-nums">{sum(stats, 'clicks')}</dd>
                </div>
              </dl>
            </article>
          </div>
        </>
      )}
    </section>
  );
}
