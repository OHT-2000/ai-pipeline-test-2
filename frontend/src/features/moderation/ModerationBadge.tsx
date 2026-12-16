import { cn } from '../../lib/cn';
import {
  ACCOUNT_STATUS_LABELS,
  LISTING_STATUS_LABELS,
  REPORT_STATUS_LABELS,
} from './moderationTypes';

type Tone = 'neutral' | 'success' | 'warning' | 'danger' | 'info';

const TONES: Record<Tone, string> = {
  neutral: 'border-border-control text-text',
  success: 'border-success text-success',
  warning: 'border-warning text-warning',
  danger: 'border-danger text-danger',
  info: 'border-info text-info',
};

const REPORT_TONES: Record<string, Tone> = {
  OPEN: 'warning',
  ACTIONED: 'success',
  DISMISSED: 'neutral',
};

const LISTING_TONES: Record<string, Tone> = {
  ACTIVE: 'success',
  SUSPENDED: 'danger',
  SOLD: 'info',
  EXPIRED: 'neutral',
  DRAFT: 'neutral',
  ARCHIVED: 'neutral',
};

const ACCOUNT_TONES: Record<string, Tone> = {
  ACTIVE: 'success',
  SUSPENDED: 'danger',
  PENDING_DELETION: 'warning',
  DELETED: 'neutral',
};

export function ModerationBadge({
  value,
  kind = 'report',
}: {
  value: string;
  kind?: 'report' | 'listing' | 'account';
}) {
  const labels =
    kind === 'listing'
      ? LISTING_STATUS_LABELS
      : kind === 'account'
        ? ACCOUNT_STATUS_LABELS
        : REPORT_STATUS_LABELS;
  const tones = kind === 'listing' ? LISTING_TONES : kind === 'account' ? ACCOUNT_TONES : REPORT_TONES;
  const tone = tones[value] ?? 'neutral';
  return (
    <span
      className={cn(
        'inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-xs font-semibold',
        TONES[tone],
      )}
    >
      <span aria-hidden="true">●</span>
      {labels[value] ?? value}
    </span>
  );
}
