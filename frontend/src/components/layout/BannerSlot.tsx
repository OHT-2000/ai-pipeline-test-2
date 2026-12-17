import { useEffect, useRef, useState } from 'react';
import { bannersApi } from '../../features/banners/bannersApi';
import type { BannerSlotName, PublicBanner } from '../../features/banners/bannerTypes';
import { cn } from '../../lib/cn';

export interface BannerSlotProps {
  slot: BannerSlotName;
  className?: string;
}

/**
 * Public marketing banner region (FEAT-011). An empty, loading or failed slot renders nothing so
 * pages keep their own layout. Once a banner renders, one aggregate impression is recorded for it.
 */
export function BannerSlot({ slot, className }: BannerSlotProps) {
  const [banners, setBanners] = useState<PublicBanner[]>([]);
  const recorded = useRef(new Set<string>());

  useEffect(() => {
    let cancelled = false;
    setBanners([]);
    bannersApi
      .list(slot)
      .then((items) => {
        if (!cancelled) {
          setBanners(items);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setBanners([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [slot]);

  useEffect(() => {
    for (const banner of banners) {
      if (!recorded.current.has(banner.id)) {
        recorded.current.add(banner.id);
        void bannersApi.impression(banner.id).catch(() => undefined);
      }
    }
  }, [banners]);

  if (banners.length === 0) {
    return null;
  }

  return (
    <div data-banner-slot={slot} className={cn('space-y-3', className)}>
      {banners.map((banner) => (
        <a
          key={banner.id}
          href={`/api/v1/banners/${encodeURIComponent(banner.id)}/click`}
          rel="noopener"
          className="focus-ring block overflow-hidden rounded-md border border-border bg-surface"
        >
          <img
            src={banner.imageUrl}
            alt={banner.altText}
            loading="lazy"
            className={cn(
              'w-full object-cover',
              slot === 'HOME_HERO' ? 'aspect-[16/9]' : 'aspect-[3/2]',
            )}
          />
        </a>
      ))}
    </div>
  );
}
