import { useEffect, useRef, useState } from 'react';
import { NoAccessPage } from '../../components/pages/NoAccessPage';
import { Alert } from '../../components/ui/Alert';
import { Button } from '../../components/ui/Button';
import { EmptyState } from '../../components/ui/EmptyState';
import { FormField, fieldDescriptionIds } from '../../components/ui/FormField';
import { Input } from '../../components/ui/Input';
import { Skeleton } from '../../components/ui/Skeleton';
import { isApiError } from '../../lib/errors';
import { adminMetricsApi, type MetricSeries, type MetricsResponse } from './adminMetricsApi';
import {
  daysAgoIsoDate,
  formatDay,
  formatMetricValue,
  latestPoint,
  metricLabel,
  rangeInDays,
  todayIsoDate,
  trendText,
} from './metricFormat';

interface FieldErrors {
  from?: string;
  to?: string;
}

function Sparkline({ series }: { series: MetricSeries }) {
  const values = series.points.map((point) => point.value);
  const max = Math.max(...values, 0);
  return (
    <div className="mt-3 flex h-12 items-end gap-0.5" aria-hidden="true">
      {series.points.map((point) => (
        <span
          key={point.date}
          className="min-w-0 flex-1 rounded-sm bg-primary"
          style={{ height: `${max === 0 ? 4 : Math.max(4, (point.value / max) * 100)}%` }}
        />
      ))}
    </div>
  );
}

export function MetricsDashboardPage() {
  const initialFrom = daysAgoIsoDate(6);
  const initialTo = todayIsoDate();
  const [fromInput, setFromInput] = useState(initialFrom);
  const [toInput, setToInput] = useState(initialTo);
  const [range, setRange] = useState({ from: initialFrom, to: initialTo });
  const [data, setData] = useState<MetricsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);
  const [forbidden, setForbidden] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [announcement, setAnnouncement] = useState('');
  const [retryAfter, setRetryAfter] = useState(0);
  const [reload, setReload] = useState(0);
  const fromRef = useRef<HTMLInputElement>(null);
  const toRef = useRef<HTMLInputElement>(null);
  const errorRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError(null);
    setForbidden(false);
    adminMetricsApi
      .metrics(range.from, range.to)
      .then((result) => {
        if (!cancelled) {
          setData(result);
          setAnnouncement(`Showing metrics from ${result.from} to ${result.to}.`);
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
              if (violation.field === 'from') {
                next.from = violation.message;
              }
              if (violation.field === 'to') {
                next.to = violation.message;
              }
            }
            if (!next.from && !next.to) {
              next.to = 'Choose a valid date range.';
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
  }, [range, reload]);

  useEffect(() => {
    if (fieldErrors.from) {
      fromRef.current?.focus();
    } else if (fieldErrors.to) {
      toRef.current?.focus();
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

  function applyRange() {
    const next: FieldErrors = {};
    if (!fromInput) {
      next.from = 'Choose a start date.';
    }
    if (!toInput) {
      next.to = 'Choose an end date.';
    }
    if (!next.from && !next.to) {
      if (fromInput > toInput) {
        next.to = 'The start date must not be after the end date.';
      } else if (rangeInDays(fromInput, toInput) > 366) {
        next.to = 'Choose a range of at most 366 days.';
      }
    }
    setFieldErrors(next);
    if (Object.keys(next).length > 0) {
      return;
    }
    setRetryAfter(0);
    setRange({ from: fromInput, to: toInput });
  }

  const hasData = data?.metrics.some((series) => series.points.length > 0) ?? false;
  const apiError = isApiError(error) ? error : null;

  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Metrics</h1>
        <p className="text-text-muted">Aggregated data only - no personal information.</p>
      </header>

      <form
        className="flex flex-wrap items-start gap-3"
        onSubmit={(event) => {
          event.preventDefault();
          applyRange();
        }}
      >
        <FormField id="metrics-from" label="From" error={fieldErrors.from}>
          <Input
            ref={fromRef}
            id="metrics-from"
            type="date"
            value={fromInput}
            invalid={Boolean(fieldErrors.from)}
            aria-describedby={fieldDescriptionIds('metrics-from', { error: fieldErrors.from })}
            onChange={(event) => setFromInput(event.target.value)}
          />
        </FormField>
        <FormField id="metrics-to" label="To" error={fieldErrors.to}>
          <Input
            ref={toRef}
            id="metrics-to"
            type="date"
            value={toInput}
            invalid={Boolean(fieldErrors.to)}
            aria-describedby={fieldDescriptionIds('metrics-to', { error: fieldErrors.to })}
            onChange={(event) => setToInput(event.target.value)}
          />
        </FormField>
        <div className="flex min-h-control items-end">
          <Button type="submit" disabled={retryAfter > 0}>
            Apply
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
            title={apiError?.status === 503 ? 'Service temporarily unavailable' : 'Metrics unavailable'}
            action={
              <Button variant="secondary" onClick={() => setReload((value) => value + 1)}>
                Try again
              </Button>
            }
          >
            {apiError?.message ?? 'The metrics could not be loaded.'}
            {apiError?.correlationId ? (
              <span className="mt-1 block font-mono text-xs">
                Correlation id: {apiError.correlationId}
              </span>
            ) : null}
          </Alert>
        </div>
      ) : loading ? (
        <div className="space-y-3">
          <Skeleton className="h-12 w-full" label="Loading metrics" />
          <div className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3">
            <Skeleton className="h-44 w-full" />
            <Skeleton className="h-44 w-full" />
            <Skeleton className="h-44 w-full" />
          </div>
        </div>
      ) : data && !hasData ? (
        <EmptyState
          title="No data for this period."
          description="Choose a different date range to see aggregated metrics."
          action={
            <Button variant="secondary" onClick={() => fromRef.current?.focus()}>
              Change date range
            </Button>
          }
        />
      ) : data ? (
        <>
          <p role="status" aria-live="polite" className="text-sm text-text-muted">
            {announcement}
          </p>
          <ul className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3">
            {data.metrics.map((series) => {
              const label = metricLabel(series.name);
              const latest = latestPoint(series.points);
              return (
                <li
                  key={series.name}
                  className="min-w-0 rounded-md border border-border bg-surface p-4"
                >
                  <h2 className="text-lg font-semibold text-text">{label}</h2>
                  <p className="mt-2 text-2xl font-semibold tabular-nums text-text">
                    {latest === null ? 'No data' : formatMetricValue(series.name, latest)}
                  </p>
                  <p className="mt-1 text-sm text-text-muted">
                    {trendText(series.points, series.name)}
                  </p>
                  {series.points.length > 0 ? <Sparkline series={series} /> : null}
                  <details className="mt-3">
                    <summary className="focus-ring cursor-pointer text-sm font-medium">
                      Daily values for {label}
                    </summary>
                    {series.points.length === 0 ? (
                      <p className="mt-2 text-sm text-text-muted">No points in this range.</p>
                    ) : (
                      <ul className="mt-2 space-y-1 text-sm">
                        {series.points.map((point) => (
                          <li key={point.date} className="flex justify-between gap-3">
                            <span>{formatDay(point.date)}</span>
                            <span className="tabular-nums">
                              {formatMetricValue(series.name, point.value)}
                            </span>
                          </li>
                        ))}
                      </ul>
                    )}
                  </details>
                </li>
              );
            })}
          </ul>
        </>
      ) : null}
    </section>
  );
}
