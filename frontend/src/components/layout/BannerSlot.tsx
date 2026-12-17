import { useEffect, useRef, useState } from 'react';
import { bannersApi } from '../../features/banners/bannersApi';
import type { BannerSlotName, PublicBanner } from '../../features/banners/bannerTypes';
import { cn } from '../../lib/cn';

export interface BannerSlotProps {
  slot: BannerSlotName;
  className?: string;
}

/**
 * Public marketing banner region (FEAT-011). The loading state reserves the slot's aspect ratio;
 * an empty or failed slot renders nothing. Once a banner renders, one aggregate impression is recorded.
 */
export function BannerSlot({ slot, className }: BannerSlotProps) {
  const [banners, setBanners] = useState<PublicBanner[]>([]);
  const [loading, setLoading] = useState(true);
  const recorded = useRef(new Set<string>());

  useEffect(() => {
    let cancelled = false;
    setBanners([]);
    setLoading(true);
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
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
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

  if (loading) {
    return (
      <div
        data-banner-slot={slot}
        aria-hidden="true"
        className={cn(
          'w-full animate-pulse rounded-md bg-surface-muted',
          slot === 'HOME_HERO' ? 'aspect-[16/9]' : 'aspect-[3/2]',
          className,
        )}
      />
    );
  }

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
            width={slot === 'HOME_HERO' ? 1280 : 1200}
            height={slot === 'HOME_HERO' ? 720 : 800}
            loading={slot === 'HOME_HERO' ? 'eager' : 'lazy'}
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
