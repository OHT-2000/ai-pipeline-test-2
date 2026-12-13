export interface BannerSlotProps {
  label: string;
}

/** Marketing banner region owned by FEAT-011; an empty slot renders nothing visible. */
export function BannerSlot({ label }: BannerSlotProps) {
  return <div data-banner-slot={label} />;
}
