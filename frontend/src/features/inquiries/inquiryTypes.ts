export type InquiryRole = 'buyer' | 'seller';
export type InquiryStatus = 'OPEN' | 'CLOSED';

export interface InquiryParticipant {
  id: string;
  displayName: string;
  city: string | null;
}

export interface InquiryMessage {
  id: string;
  senderId: string;
  senderDisplayName: string;
  body: string;
  createdAt: string;
}

export interface InquiryView {
  id: string;
  listingId: string;
  listingTitle: string;
  status: InquiryStatus;
  lastActivityAt: string;
  createdAt: string;
  closedAt: string | null;
  viewerRole: InquiryRole;
  canClose: boolean;
  buyer: InquiryParticipant;
  seller: InquiryParticipant;
  messages: InquiryMessage[];
}

export interface InquirySummary {
  id: string;
  listingId: string;
  listingTitle: string;
  status: InquiryStatus;
  lastActivityAt: string;
  createdAt: string;
  viewerRole: InquiryRole;
  canClose: boolean;
  counterparty: InquiryParticipant;
}

export interface InquiryPage {
  content: InquirySummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}
