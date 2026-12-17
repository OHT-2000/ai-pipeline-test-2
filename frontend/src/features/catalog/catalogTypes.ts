import type { CommentView } from '../comments/commentTypes';
import type { Category, Money } from '../listings/listingTypes';

export interface SellerContact {
  email: string | null;
  phone: string | null;
}

export interface SellerSummary {
  id: string;
  displayName: string;
  city: string | null;
  contact: SellerContact | null;
}

export interface RatingSummary {
  average: number;
  count: number;
}

export interface CatalogAuction {
  startPrice: Money;
  buyNowPrice: Money | null;
  minimumIncrement: Money;
  endsAt: string;
  status: string;
  currentHighBid: Money | null;
  bidCount: number;
}

export interface CatalogImage {
  id: string;
  mediaId: string;
  previewUrl: string;
  primary: boolean;
  width: number;
  height: number;
}

export interface CatalogCard {
  id: string;
  title: string;
  primaryImageUrl: string | null;
  saleMode: 'FIXED_PRICE' | 'AUCTION';
  price: Money | null;
  currentHighBid: Money | null;
  bidCount: number;
  endsAt: string | null;
  timeRemainingSeconds: number | null;
  postedAt: string | null;
  rating: RatingSummary | null;
  commentCount: number;
  reserveMet: boolean;
  seller: SellerSummary;
  category: Category;
}

export interface CatalogDetail extends CatalogCard {
  description: string;
  condition: string;
  status: 'ACTIVE' | 'SOLD' | 'EXPIRED' | 'DRAFT' | 'SUSPENDED' | 'ARCHIVED';
  images: CatalogImage[];
  auction: CatalogAuction | null;
  comments: CommentView[];
  canBid: boolean;
  canBuyNow: boolean;
}

export interface CatalogPage {
  content: CatalogCard[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CatalogSearchParams {
  query?: string;
  category?: string;
  saleMode?: string;
  minPriceMinor?: string;
  maxPriceMinor?: string;
  postedFrom?: string;
  postedTo?: string;
  sort?: string;
  page?: string;
  size?: string;
}
