import type { BannerAdminView, BannerInput, BannerSlotName } from './bannerTypes';
import { BANNER_SLOTS } from './bannerTypes';

export type BannerField =
  | 'title'
  | 'mediaId'
  | 'altText'
  | 'targetUrl'
  | 'slot'
  | 'startsAt'
  | 'endsAt'
  | 'priority'
  | 'maxClicks'
  | 'version';

export type BannerErrors = Partial<Record<BannerField, string>>;

export const BANNER_FIELD_IDS: Record<BannerField, string> = {
  title: 'banner-title',
  mediaId: 'banner-image',
  altText: 'banner-alt',
  targetUrl: 'banner-target',
  slot: 'banner-slot',
  startsAt: 'banner-starts',
  endsAt: 'banner-ends',
  priority: 'banner-priority',
  maxClicks: 'banner-max-clicks',
  version: 'banner-version',
};

export interface BannerFormValues {
  title: string;
  mediaId: string;
  altText: string;
  targetUrl: string;
  slot: BannerSlotName;
  startsAt: string;
  endsAt: string;
  active: boolean;
  priority: string;
  maxClicks: string;
}

const MAX_TARGET_LENGTH = 2048;

function pad(value: number): string {
  return String(value).padStart(2, '0');
}

export function toLocalDateTimeInput(iso: string | null | undefined): string {
  if (!iso) {
    return '';
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return '';
  }
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(
    date.getHours(),
  )}:${pad(date.getMinutes())}`;
}

export function toIsoInstant(value: string): string | null {
  if (!value) {
    return null;
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

export function todayIsoDate(): string {
  const now = new Date();
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export function daysAgoIsoDate(days: number): string {
  const date = new Date();
  date.setDate(date.getDate() - days);
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function emptyBannerForm(): BannerFormValues {
  const start = new Date();
  start.setMinutes(0, 0, 0);
  const end = new Date(start);
  end.setDate(end.getDate() + 7);
  return {
    title: '',
    mediaId: '',
    altText: '',
    targetUrl: '',
    slot: 'HOME_HERO',
    startsAt: toLocalDateTimeInput(start.toISOString()),
    endsAt: toLocalDateTimeInput(end.toISOString()),
    active: true,
    priority: '100',
    maxClicks: '',
  };
}

export function formFromBanner(banner: BannerAdminView): BannerFormValues {
  return {
    title: banner.title,
    mediaId: banner.mediaId,
    altText: banner.altText,
    targetUrl: banner.targetUrl,
    slot: banner.slot,
    startsAt: toLocalDateTimeInput(banner.startsAt),
    endsAt: toLocalDateTimeInput(banner.endsAt),
    active: banner.active,
    priority: String(banner.priority),
    maxClicks: banner.maxClicks === null ? '' : String(banner.maxClicks),
  };
}

function isHttpsUrl(value: string): boolean {
  if (value.length > MAX_TARGET_LENGTH) {
    return false;
  }
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && url.hostname.length > 0;
  } catch {
    return false;
  }
}

export function validateBannerForm(values: BannerFormValues): BannerErrors {
  const errors: BannerErrors = {};
  const title = values.title.trim();
  if (!title) {
    errors.title = 'Enter a banner title.';
  } else if (title.length > 120) {
    errors.title = 'The title must be 120 characters or fewer.';
  }

  if (!values.mediaId) {
    errors.mediaId = 'Upload a banner image.';
  }

  const altText = values.altText.trim();
  if (altText.length < 5 || altText.length > 200) {
    errors.altText = 'Alt text must be between 5 and 200 characters.';
  }

  const targetUrl = values.targetUrl.trim();
  if (!targetUrl) {
    errors.targetUrl = 'Enter the destination URL.';
  } else if (!isHttpsUrl(targetUrl)) {
    errors.targetUrl = 'Use an absolute https URL of at most 2048 characters.';
  }

  if (!BANNER_SLOTS.some((slot) => slot.value === values.slot)) {
    errors.slot = 'Choose a banner slot.';
  }

  const start = values.startsAt ? new Date(values.startsAt) : null;
  const end = values.endsAt ? new Date(values.endsAt) : null;
  if (!start || Number.isNaN(start.getTime())) {
    errors.startsAt = 'Choose a start date and time.';
  }
  if (!end || Number.isNaN(end.getTime())) {
    errors.endsAt = 'Choose an end date and time.';
  } else if (start && !Number.isNaN(start.getTime()) && end.getTime() <= start.getTime()) {
    errors.endsAt = 'The end must be after the start.';
  }

  if (!/^-?\d+$/.test(values.priority.trim())) {
    errors.priority = 'Priority must be a whole number.';
  }

  if (values.maxClicks.trim()) {
    const maxClicks = Number(values.maxClicks);
    if (!/^\d+$/.test(values.maxClicks.trim()) || !Number.isInteger(maxClicks) || maxClicks < 1) {
      errors.maxClicks = 'Max clicks must be a positive whole number, or empty for no cap.';
    }
  }

  return errors;
}

export function buildBannerInput(values: BannerFormValues, version?: number): BannerInput {
  const startsAt = toIsoInstant(values.startsAt);
  const endsAt = toIsoInstant(values.endsAt);
  return {
    title: values.title.trim(),
    mediaId: values.mediaId,
    altText: values.altText.trim(),
    targetUrl: values.targetUrl.trim(),
    slot: values.slot,
    startsAt: startsAt ?? '',
    endsAt: endsAt ?? '',
    active: values.active,
    priority: Number(values.priority.trim() || '100'),
    maxClicks: values.maxClicks.trim() ? Number(values.maxClicks) : null,
    ...(version === undefined ? {} : { version }),
  };
}

export function serverViolationsToErrors(
  violations: Array<{ field: string; message: string }>,
): BannerErrors {
  const errors: BannerErrors = {};
  for (const violation of violations) {
    const field = violation.field as BannerField;
    if (field in BANNER_FIELD_IDS && !errors[field]) {
      errors[field] = violation.message;
    }
  }
  return errors;
}

export function errorSummary(errors: BannerErrors): Array<{ field: BannerField; message: string }> {
  return (Object.keys(BANNER_FIELD_IDS) as BannerField[])
    .filter((field) => Boolean(errors[field]))
    .map((field) => ({ field, message: errors[field] ?? '' }));
}
