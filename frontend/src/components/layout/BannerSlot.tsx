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

  const homeHero = slot === 'HOME_HERO';
  const frameClass = homeHero ? 'max-w-[1200px] aspect-[3/1]' : 'aspect-[3/2]';

  if (loading) {
    return (
      <div
        data-banner-slot={slot}
        aria-hidden="true"
        className={cn('w-full animate-pulse rounded-md bg-surface-muted', frameClass, className)}
      />
    );
  }

  if (banners.length === 0) {
    return null;
  }

  return (
    <div
      data-banner-slot={slot}
      className={cn('w-full space-y-3', homeHero && 'max-w-[1200px]', className)}
    >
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
            width={1200}
            height={homeHero ? 400 : 800}
            loading={homeHero ? 'eager' : 'lazy'}
            className={cn(
              'w-full object-cover',
              homeHero ? 'aspect-[3/1] max-h-[400px]' : 'aspect-[3/2]',
            )}
          />
        </a>
      ))}
    </div>
  );
}
