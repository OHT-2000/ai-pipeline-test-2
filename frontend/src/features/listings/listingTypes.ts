export interface Money {
  amountMinor: number;
  currency: 'EUR';
}

export interface Category {
  id: string;
  slug: string;
  name: string;
}

export interface ListingImage {
  id: string;
  mediaId: string;
  previewUrl: string;
  primary: boolean;
  width: number;
  height: number;
}

export interface AuctionView {
  startPrice: Money;
  reservePrice: Money | null;
  buyNowPrice: Money | null;
  minimumIncrement: Money;
  endsAt: string;
  status: string;
  currentHighBid: Money | null;
  bidCount: number;
}

export interface ListingManageView {
  id: string;
  status: 'DRAFT' | 'ACTIVE' | 'SUSPENDED' | 'ARCHIVED' | 'SOLD' | 'EXPIRED';
  version: number;
  title: string;
  description: string;
  category: Category;
  condition: 'NEW' | 'LIKE_NEW' | 'GOOD' | 'FAIR' | 'FOR_PARTS';
  saleMode: 'FIXED_PRICE' | 'AUCTION';
  price: Money | null;
  auction: AuctionView | null;
  images: ListingImage[];
  publishedAt: string | null;
  archivedAt: string | null;
  suspendedReasonCode: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ListingPage {
  content: ListingManageView[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface MediaUpload {
  mediaId: string;
  status: 'READY';
  storagePath: string;
  width: number;
  height: number;
  contentType: string;
  byteSize: number;
  contentUrl: string;
}

export interface AuctionInput {
  startPrice: Money;
  reservePrice: Money | null;
  buyNowPrice: Money | null;
  minimumIncrement: Money;
  endsAt: string;
}

export interface ListingDraft {
  title: string;
  description: string;
  categoryId: string;
  condition: string;
  saleMode: string;
  price: Money | null;
  auction: AuctionInput | null;
}
