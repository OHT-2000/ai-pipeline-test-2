const METRIC_LABELS: Record<string, string> = {
  registrations_total: 'Registrations',
  listings_published_total: 'Listings published',
  bids_accepted_total: 'Bids accepted',
  orders_paid_total: 'Orders paid',
  banner_impressions_total: 'Banner impressions',
  banner_clicks_total: 'Banner clicks',
  comments_total: 'Comments',
  ratings_total: 'Ratings',
  rating_score_total: 'Rating score total',
  rating_average_milli: 'Rating average',
  scheduled_job_failures_total: 'Scheduled job failures',
};

const NUMBER = new Intl.NumberFormat('en');
const DAY = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeZone: 'UTC' });
const DATE_TIME = new Intl.DateTimeFormat('en', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'UTC',
});

export function metricLabel(name: string): string {
  return METRIC_LABELS[name] ?? name;
}

export function isAverageMetric(name: string): boolean {
  return name === 'rating_average_milli';
}

export function formatMetricValue(name: string, value: number): string {
  if (isAverageMetric(name)) {
    return `${(value / 1000).toFixed(2)} / 5`;
  }
  return NUMBER.format(value);
}

export function formatDay(isoDate: string): string {
  return DAY.format(new Date(`${isoDate}T00:00:00Z`));
}

export function formatDateTime(value: string): string {
  return DATE_TIME.format(new Date(value));
}

export function todayIsoDate(): string {
  return new Date().toISOString().slice(0, 10);
}

export function daysAgoIsoDate(days: number): string {
  const date = new Date();
  date.setUTCDate(date.getUTCDate() - days);
  return date.toISOString().slice(0, 10);
}

export function rangeInDays(from: string, to: string): number {
  const start = Date.parse(`${from}T00:00:00Z`);
  const end = Date.parse(`${to}T00:00:00Z`);
  if (Number.isNaN(start) || Number.isNaN(end)) {
    return Number.NaN;
  }
  return Math.round((end - start) / 86_400_000);
}

export function latestPoint(points: Array<{ date: string; value: number }>): number | null {
  return points.length === 0 ? null : points[points.length - 1]?.value ?? null;
}

export function trendText(points: Array<{ date: string; value: number }>, name: string): string {
  if (points.length === 0) {
    return 'No data in this range';
  }
  if (points.length === 1) {
    return 'One day with data';
  }
  const first = points[0]?.value ?? 0;
  const last = points[points.length - 1]?.value ?? 0;
  if (last === first) {
    return 'No change across the range';
  }
  const direction = last > first ? 'Up' : 'Down';
  return `${direction} by ${formatMetricValue(name, Math.abs(last - first))} across the range`;
}
