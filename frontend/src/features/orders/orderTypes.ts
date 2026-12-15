import type { Money } from '../listings/listingTypes';

export type OrderStatus = 'AWAITING_PAYMENT' | 'PAID' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED';
export type OrderRole = 'buyer' | 'seller';

export interface OrderParty {
  id: string;
  displayName: string;
}

export interface OrderContact {
  email: string | null;
  phone: string | null;
}

export interface OrderPayment {
  provider: 'SIMULATED';
  status: 'CAPTURED';
  capturedAt: string;
}

export interface OrderRating {
  stars: number;
  createdAt: string;
}

export interface OrderView {
  id: string;
  status: OrderStatus;
  origin: 'BUY_NOW' | 'AUCTION_WIN';
  listingId: string;
  listingTitle: string;
  buyer: OrderParty;
  seller: OrderParty;
  itemPrice: Money;
  fee: Money;
  total: Money;
  paymentDueAt: string;
  paidAt: string | null;
  completedAt: string | null;
  createdAt: string;
  counterpartyContact: OrderContact | null;
  payment: OrderPayment | null;
  canRate: boolean;
  rating: OrderRating | null;
}

export interface OrderSummary {
  id: string;
  status: OrderStatus;
  origin: 'BUY_NOW' | 'AUCTION_WIN';
  listingId: string;
  listingTitle: string;
  itemPrice: Money;
  fee: Money;
  total: Money;
  paymentDueAt: string;
  createdAt: string;
  counterparty: OrderParty;
}

export interface OrderPage {
  content: OrderSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface RatingResponse {
  orderId: string;
  listingId: string;
  stars: number;
  createdAt: string;
}
