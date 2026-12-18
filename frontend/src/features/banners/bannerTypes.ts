export type BannerSlotName = 'HOME_HERO' | 'CATALOG_SIDE' | 'LISTING_DETAIL';

export const BANNER_SLOTS: Array<{ value: BannerSlotName; label: string }> = [
  { value: 'HOME_HERO', label: 'Home hero' },
  { value: 'CATALOG_SIDE', label: 'Catalog side' },
  { value: 'LISTING_DETAIL', label: 'Listing detail' },
];

export interface BannerSlotLayout {
  width: number;
  height: number;
  frameClass: string;
  containerClass: string;
}

export const BANNER_SLOT_LAYOUT: Record<BannerSlotName, BannerSlotLayout> = {
  HOME_HERO: {
    width: 1200,
    height: 400,
    frameClass: 'max-w-[1200px] aspect-[3/1] max-h-[400px]',
    containerClass: 'max-w-[1200px]',
  },
  CATALOG_SIDE: {
    width: 640,
    height: 480,
    frameClass: 'max-w-[640px] aspect-[4/3] max-h-[480px]',
    containerClass: 'max-w-[640px]',
  },
  LISTING_DETAIL: {
    width: 300,
    height: 300,
    frameClass: 'max-w-[300px] aspect-square max-h-[300px]',
    containerClass: 'max-w-[300px]',
  },
};

export interface PublicBanner {
  id: string;
  title: string;
  imageUrl: string;
  altText: string;
  targetUrl: string;
  slot: BannerSlotName;
}

export interface BannerAdminView {
  id: string;
  title: string;
  mediaId: string;
  imageUrl: string;
  altText: string;
  targetUrl: string;
  slot: BannerSlotName;
  active: boolean;
  priority: number;
  maxClicks: number | null;
  startsAt: string;
  endsAt: string;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
  deletedAt: string | null;
  deleted: boolean;
  version: number;
}

export interface BannerPage {
  content: BannerAdminView[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface BannerStatistic {
  date: string;
  impressions: number;
  clicks: number;
}

export interface BannerInput {
  title: string;
  mediaId: string;
  altText: string;
  targetUrl: string;
  slot: BannerSlotName;
  startsAt: string;
  endsAt: string;
  active: boolean;
  priority: number;
  maxClicks: number | null;
  version?: number;
}

export interface MediaUploadResult {
  mediaId: string;
  status: string;
  storagePath: string;
  width: number;
  height: number;
  contentType: string;
  byteSize: number;
  contentUrl: string;
}
