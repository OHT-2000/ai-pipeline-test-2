import { ImageIcon } from 'lucide-react';
import { BANNER_SLOTS, type BannerSlotName } from './bannerTypes';
import type { BannerFormValues } from './bannerSchema';
import { cn } from '../../lib/cn';

export function slotLabel(slot: BannerSlotName): string {
  return BANNER_SLOTS.find((entry) => entry.value === slot)?.label ?? slot;
}

function formatRange(startsAt: string, endsAt: string): string {
  const format = (value: string) => {
    const date = new Date(value);
    return Number.isNaN(date.getTime())
      ? '—'
      : new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'short' }).format(date);
  };
  return `${format(startsAt)} – ${format(endsAt)}`;
}

export interface BannerPreviewProps {
  values: BannerFormValues;
  previewUrl: string | null;
}

export function BannerPreview({ values, previewUrl }: BannerPreviewProps) {
  return (
    <aside aria-label="Banner preview" className="space-y-3 rounded-md border border-border bg-surface p-4">
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg">Preview</h2>
        <span className="rounded-full border border-border px-2 py-0.5 text-xs font-medium text-text-muted">
          {slotLabel(values.slot)}
        </span>
      </div>
      {previewUrl ? (
        <img
          src={previewUrl}
          alt={values.altText.trim() || 'Banner image preview'}
          className={cn(
            'w-full rounded-sm border border-border object-cover',
            values.slot === 'HOME_HERO' ? 'aspect-[3/1] max-h-[400px]' : 'aspect-[3/2]',
          )}
        />
      ) : (
        <div
          className={cn(
            'flex flex-col items-center justify-center gap-2 rounded-sm border border-dashed border-border-control bg-surface-muted text-text-muted',
            values.slot === 'HOME_HERO' ? 'aspect-[3/1] max-h-[400px]' : 'aspect-[3/2]',
          )}
        >
          <ImageIcon aria-hidden="true" className="h-8 w-8" />
          <p className="text-sm">Image preview</p>
        </div>
      )}
      <div className="space-y-1">
        <p className="text-base font-semibold">{values.title.trim() || 'Banner title'}</p>
        <p className="text-sm text-text-muted">
          {values.altText.trim() || 'Alt text describes the campaign for screen-reader users.'}
        </p>
        <p className="break-all text-sm text-primary underline underline-offset-2">
          {values.targetUrl.trim() || 'https://example.com/destination'}
        </p>
      </div>
      <dl className="grid grid-cols-2 gap-2 text-sm">
        <div>
          <dt className="font-medium">Window</dt>
          <dd className="text-text-muted">{formatRange(values.startsAt, values.endsAt)}</dd>
        </div>
        <div>
          <dt className="font-medium">Status</dt>
          <dd className="text-text-muted">{values.active ? 'Active' : 'Inactive'}</dd>
        </div>
        <div>
          <dt className="font-medium">Priority</dt>
          <dd className="text-text-muted">{values.priority.trim() || '100'}</dd>
        </div>
        <div>
          <dt className="font-medium">Click cap</dt>
          <dd className="text-text-muted">{values.maxClicks.trim() || 'No cap'}</dd>
        </div>
      </dl>
    </aside>
  );
}
