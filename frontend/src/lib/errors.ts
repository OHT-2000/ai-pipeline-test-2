export const GENERIC_ERROR_MESSAGE = 'Something went wrong. Try again.';

/**
 * Canonical `problem+json` code to safe, user-facing copy. The catalogue is
 * checked against `specifications/contracts/error-codes.md` by a unit test.
 */
export const ERROR_MESSAGES = {
  MARKETPLACE_VALIDATION_FAILED: 'Check the highlighted fields and try again.',
  MARKETPLACE_INVALID_FILTER:
    'One or more filters are not valid. Clear the filters and try again.',
  MARKETPLACE_INVALID_PRICE_TERMS:
    'Enter a valid price. Fixed price must be between 1.00 € and 1 000 000.00 €; auction terms must satisfy the minimum increment, reserve and buy-now rules.',
  MARKETPLACE_INVALID_AUCTION_WINDOW: 'Choose an end time between 1 hour and 30 days from now.',
  MARKETPLACE_WEAK_PASSWORD:
    'Use 12–128 characters with at least three of: lower case, upper case, number, symbol.',
  MARKETPLACE_CONSENT_REQUIRED: 'Accept the terms and privacy notice to continue.',
  MARKETPLACE_UNSUPPORTED_IMAGE:
    'Use a JPEG, PNG or WebP image between 400×400 and 6000×6000 pixels.',
  MARKETPLACE_IMAGE_LIMIT_EXCEEDED: 'A listing can have at most 8 images.',
  MARKETPLACE_INVALID_MESSAGE: 'Comments and messages must be plain text within the allowed length.',
  MARKETPLACE_INVALID_ROLE: 'That role cannot be changed here.',
  MARKETPLACE_IDEMPOTENCY_KEY_REQUIRED:
    'The request could not be completed safely. Reload and try again.',
  MARKETPLACE_UNAUTHENTICATED: 'Sign in to continue.',
  MARKETPLACE_INVALID_CREDENTIALS: 'Email or password is incorrect.',
  MARKETPLACE_INVALID_REFRESH_TOKEN: 'Your session has expired. Sign in again.',
  MARKETPLACE_FORBIDDEN: 'You do not have permission to do that.',
  MARKETPLACE_NOT_OWNER: 'Only the seller who owns this listing can change it.',
  MARKETPLACE_ACCOUNT_SUSPENDED:
    'This account is suspended. Contact support if you believe this is a mistake.',
  MARKETPLACE_ACCOUNT_PENDING_DELETION:
    'This account is scheduled for deletion. You can cancel the deletion from the privacy page.',
  MARKETPLACE_SELF_BIDDING: 'You cannot bid on your own listing.',
  MARKETPLACE_SELF_PURCHASE: 'You cannot buy or pay for your own listing.',
  MARKETPLACE_SELF_ROLE_CHANGE: 'You cannot change your own role.',
  MARKETPLACE_SELF_MODERATION: 'You cannot moderate your own content or account.',
  MARKETPLACE_FORBIDDEN_TARGET: 'This account cannot be moderated by you.',
  MARKETPLACE_NOT_FOUND: 'This page or listing is not available.',
  MARKETPLACE_MEDIA_NOT_FOUND: 'That image is not available. Upload it again.',
  MARKETPLACE_EMAIL_TAKEN: 'An account already uses this email. Sign in or use another email.',
  MARKETPLACE_VERSION_CONFLICT:
    'This page was changed in another tab. Reload to see the latest version.',
  MARKETPLACE_INVALID_STATE_TRANSITION: 'This action is not available in the current state.',
  MARKETPLACE_BID_TOO_LOW: 'Your bid is too low. Increase the amount and try again.',
  MARKETPLACE_BID_OUTBID: 'Another bid was placed first. Review the current high bid and try again.',
  MARKETPLACE_AUCTION_CLOSED: 'This auction has ended.',
  MARKETPLACE_AUCTION_TERMS_LOCKED: 'Auction terms cannot change after the first bid.',
  MARKETPLACE_BUY_NOW_UNAVAILABLE: 'Buy now is no longer available for this listing.',
  MARKETPLACE_ALREADY_SOLD: 'This listing has already been sold.',
  MARKETPLACE_LISTING_HAS_ACTIVE_ORDER:
    'This listing has an active order and cannot be archived.',
  MARKETPLACE_CATEGORY_EXISTS: 'A category with that name already exists.',
  MARKETPLACE_CATEGORY_IN_USE: 'This category has listings and cannot be deleted.',
  MARKETPLACE_DUPLICATE_REPORT: 'You already reported this listing. Moderators are reviewing it.',
  MARKETPLACE_THREAD_CLOSED: 'This conversation is closed. You can still read it.',
  MARKETPLACE_LAST_ADMIN: 'The last admin cannot be removed.',
  MARKETPLACE_IDEMPOTENCY_CONFLICT:
    'This request conflicts with an earlier attempt. Reload and try again.',
  MARKETPLACE_PAYMENT_WINDOW_CLOSED:
    'The payment window has closed. The order can no longer be paid.',
  MARKETPLACE_DUPLICATE_RATING: 'You already rated this order.',
  MARKETPLACE_RATING_NOT_ALLOWED: 'You can rate this order after you confirm receipt.',
  MARKETPLACE_METHOD_NOT_ALLOWED: 'That action is not supported here.',
  MARKETPLACE_PAYLOAD_TOO_LARGE: 'The request is too large. Reduce the content and try again.',
  MARKETPLACE_IMAGE_TOO_LARGE: 'Each image must be 5 MB or smaller.',
  MARKETPLACE_LISTING_NOT_PUBLISHABLE:
    'This listing is not ready to publish. Complete the highlighted items.',
  MARKETPLACE_ACCOUNT_LOCKED: 'Too many failed attempts. Try again in 15 minutes.',
  MARKETPLACE_RATE_LIMITED: 'Too many requests. Try again shortly.',
  MARKETPLACE_EXPORT_THROTTLED: 'You can request one export every 24 hours. Try again later.',
  MARKETPLACE_INTERNAL_ERROR:
    'Something went wrong on our side. Try again. If it continues, share the correlation id.',
  MARKETPLACE_DEPENDENCY_UNAVAILABLE:
    'The service is temporarily unavailable. Your changes were not saved.',
  MARKETPLACE_MEDIA_STORAGE_UNAVAILABLE: 'Images cannot be saved right now. Try again in a moment.',
} as const;

export type ErrorCode = keyof typeof ERROR_MESSAGES;

export interface FieldViolation {
  field: string;
  message: string;
}

export interface ProblemDocument {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  instance?: string;
  code?: string;
  errors?: Array<{ field?: unknown; message?: unknown }>;
  meta?: Record<string, unknown>;
}

export interface ApiErrorInit {
  code: string;
  status: number;
  message?: string;
  violations?: FieldViolation[];
  correlationId?: string;
  meta?: Record<string, unknown>;
  retryAfterSeconds?: number;
}

export class ApiError extends Error {
  readonly code: string;
  readonly status: number;
  readonly violations: FieldViolation[];
  readonly correlationId?: string;
  readonly meta?: Record<string, unknown>;
  readonly retryAfterSeconds?: number;

  constructor(init: ApiErrorInit) {
    super(init.message ?? messageForCode(init.code, init.status));
    this.name = 'ApiError';
    this.code = init.code;
    this.status = init.status;
    this.violations = init.violations ?? [];
    this.correlationId = init.correlationId;
    this.meta = init.meta;
    this.retryAfterSeconds = init.retryAfterSeconds;
  }
}

export function isApiError(value: unknown): value is ApiError {
  return value instanceof ApiError;
}

export function formatMoneyMinor(amountMinor: number): string {
  const negative = amountMinor < 0;
  const absolute = Math.abs(Math.trunc(amountMinor));
  const whole = Math.floor(absolute / 100)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, ' ');
  const cents = (absolute % 100).toString().padStart(2, '0');
  return `${negative ? '-' : ''}${whole},${cents}\u00a0€`;
}

export function messageForCode(code: string, status?: number): string {
  if (Object.prototype.hasOwnProperty.call(ERROR_MESSAGES, code)) {
    return ERROR_MESSAGES[code as ErrorCode];
  }
  if (typeof status === 'number' && status >= 500) {
    return GENERIC_ERROR_MESSAGE;
  }
  return GENERIC_ERROR_MESSAGE;
}

function sanitizeServerText(value: unknown): string | null {
  if (typeof value !== 'string') {
    return null;
  }
  // Control characters are stripped so server text cannot break the UI copy.
  // eslint-disable-next-line no-control-regex
  const stripped = value.replace(/<[^>]*>/g, '').replace(/[\u0000-\u001f\u007f]/g, ' ').trim();
  return stripped.length > 0 ? stripped.slice(0, 200) : null;
}

function violationsFrom(errors: ProblemDocument['errors']): FieldViolation[] {
  if (!Array.isArray(errors)) {
    return [];
  }
  return errors.flatMap((entry) => {
    const field = sanitizeServerText(entry?.field);
    const message = sanitizeServerText(entry?.message);
    return field && message ? [{ field, message }] : [];
  });
}

function messageForProblem(problem: ProblemDocument, status: number): string {
  const code = typeof problem.code === 'string' ? problem.code : '';
  const meta = problem.meta ?? {};
  if (code === 'MARKETPLACE_BID_TOO_LOW') {
    const minimum = meta.minimumAcceptableAmountMinor;
    if (typeof minimum === 'number') {
      return `Your bid is too low. The minimum is ${formatMoneyMinor(minimum)}.`;
    }
  }
  if (code === 'MARKETPLACE_BID_OUTBID') {
    const current = meta.currentHighAmountMinor;
    if (typeof current === 'number') {
      return `Another bid was placed first. The current high bid is ${formatMoneyMinor(current)}.`;
    }
  }
  return messageForCode(code, status);
}

export function problemToApiError(
  problem: ProblemDocument,
  status: number,
  correlationId?: string,
  retryAfterSeconds?: number,
): ApiError {
  const code = typeof problem.code === 'string' && problem.code.length > 0 ? problem.code : 'UNKNOWN';
  return new ApiError({
    code,
    status,
    message: messageForProblem({ ...problem, code }, status),
    violations: violationsFrom(problem.errors),
    correlationId: typeof problem.instance === 'string' ? problem.instance : correlationId,
    meta: problem.meta,
    retryAfterSeconds,
  });
}
