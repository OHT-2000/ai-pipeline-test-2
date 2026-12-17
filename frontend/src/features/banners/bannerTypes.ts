export type BannerSlotName = 'HOME_HERO' | 'CATALOG_SIDE' | 'LISTING_DETAIL';

export const BANNER_SLOTS: Array<{ value: BannerSlotName; label: string }> = [
  { value: 'HOME_HERO', label: 'Home hero' },
  { value: 'CATALOG_SIDE', label: 'Catalog side' },
  { value: 'LISTING_DETAIL', label: 'Listing detail' },
];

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
