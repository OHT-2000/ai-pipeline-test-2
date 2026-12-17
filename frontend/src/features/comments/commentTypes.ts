export interface CommentAuthor {
  displayName: string;
}

export interface CommentView {
  id: string;
  body: string;
  author: CommentAuthor;
  createdAt: string;
  editedAt: string | null;
  version: number;
  canEdit: boolean;
  canDelete: boolean;
}

export interface CommentPage {
  content: CommentView[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export type CommentReasonCode =
  | 'PROHIBITED_ITEM'
  | 'FRAUD'
  | 'MISLEADING'
  | 'OFFENSIVE'
  | 'SPAM'
  | 'OTHER';

export const COMMENT_REASON_OPTIONS: ReadonlyArray<{ value: CommentReasonCode; label: string }> = [
  { value: 'PROHIBITED_ITEM', label: 'Prohibited item' },
  { value: 'FRAUD', label: 'Fraud or scam' },
  { value: 'MISLEADING', label: 'Misleading listing' },
  { value: 'OFFENSIVE', label: 'Offensive content' },
  { value: 'SPAM', label: 'Spam' },
  { value: 'OTHER', label: 'Other' },
];
