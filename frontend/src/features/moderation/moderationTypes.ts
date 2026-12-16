export type ReasonCode =
  | 'PROHIBITED_ITEM'
  | 'FRAUD'
  | 'MISLEADING'
  | 'OFFENSIVE'
  | 'SPAM'
  | 'OTHER';

export type ReportStatus = 'OPEN' | 'ACTIONED' | 'DISMISSED';

export type ResolutionOutcome = 'ACTIONED' | 'DISMISSED';

export type ModerationTargetType = 'LISTING' | 'USER' | 'COMMENT' | 'REPORT';

export const REASON_OPTIONS: ReadonlyArray<{ value: ReasonCode; label: string }> = [
  { value: 'PROHIBITED_ITEM', label: 'Prohibited item' },
  { value: 'FRAUD', label: 'Fraud or scam' },
  { value: 'MISLEADING', label: 'Misleading listing' },
  { value: 'OFFENSIVE', label: 'Offensive content' },
  { value: 'SPAM', label: 'Spam' },
  { value: 'OTHER', label: 'Other' },
];

export const REASON_LABELS: Record<string, string> = Object.fromEntries(
  REASON_OPTIONS.map((option) => [option.value, option.label]),
);

export const REPORT_STATUS_LABELS: Record<string, string> = {
  OPEN: 'Open',
  ACTIONED: 'Actioned',
  DISMISSED: 'Dismissed',
};

export const LISTING_STATUS_LABELS: Record<string, string> = {
  DRAFT: 'Draft',
  ACTIVE: 'Active',
  SUSPENDED: 'Suspended',
  ARCHIVED: 'Archived',
  SOLD: 'Sold',
  EXPIRED: 'Expired',
};

export const ACCOUNT_STATUS_LABELS: Record<string, string> = {
  ACTIVE: 'Active',
  SUSPENDED: 'Suspended',
  PENDING_DELETION: 'Pending deletion',
  DELETED: 'Deleted',
};

export const ACTION_LABELS: Record<string, string> = {
  HIDE_LISTING: 'Listing hidden',
  RESTORE_LISTING: 'Listing restored',
  SUSPEND_USER: 'Account suspended',
  UNSUSPEND_USER: 'Account unsuspended',
  RESOLVE_REPORT: 'Report resolved',
  DELETE_COMMENT: 'Comment deleted',
};

export const TARGET_TYPE_OPTIONS: ReadonlyArray<{ value: ModerationTargetType; label: string }> = [
  { value: 'LISTING', label: 'Listing' },
  { value: 'USER', label: 'Account' },
  { value: 'COMMENT', label: 'Comment' },
  { value: 'REPORT', label: 'Report' },
];

export const TARGET_TYPE_LABELS: Record<string, string> = Object.fromEntries(
  TARGET_TYPE_OPTIONS.map((option) => [option.value, option.label]),
);

export interface ReportSummary {
  id: string;
  status: ReportStatus;
  listingId: string;
  listingTitle: string;
  listingStatus: string;
  sellerId: string;
  sellerDisplayName: string;
  reporterId: string;
  reporterDisplayName: string;
  reasonCode: ReasonCode;
  details: string | null;
  createdAt: string;
  resolvedAt: string | null;
  resolutionOutcome: string | null;
  resolutionNotes: string | null;
}

export interface ReportPage {
  content: ReportSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ModerationAction {
  id: string;
  actorId: string;
  actorDisplayName: string;
  actorRoles: string[];
  action: string;
  targetType: ModerationTargetType;
  targetId: string;
  reasonCode: string | null;
  notes: string | null;
  createdAt: string;
}

export interface ModerationActionPage {
  content: ModerationAction[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ReportCreated {
  id: string;
  status: string;
  createdAt: string;
}

export interface ListingStatusResult {
  listingId: string;
  status: string;
}

export interface UserStatusResult {
  userId: string;
  status: string;
}

export function reasonLabel(code: string | null | undefined): string {
  return code ? (REASON_LABELS[code] ?? code) : 'No reason recorded';
}

export function formatDateTime(value: string | null): string {
  if (!value) {
    return '—';
  }
  return new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' }).format(
    new Date(value),
  );
}

export function formatAge(value: string, now: number = Date.now()): string {
  const created = new Date(value).getTime();
  if (Number.isNaN(created)) {
    return '—';
  }
  const minutes = Math.max(0, Math.round((now - created) / 60_000));
  if (minutes < 60) {
    return `${minutes} min ago`;
  }
  const hours = Math.round(minutes / 60);
  if (hours < 24) {
    return `${hours} h ago`;
  }
  const days = Math.round(hours / 24);
  return `${days} d ago`;
}
