import { apiClient } from '../../lib/apiClient';
import type { CommentPage, CommentReasonCode, CommentView } from './commentTypes';

function pageQuery(page: number, size: number): string {
  return `?page=${page}&size=${size}`;
}

export const commentsApi = {
  list(listingId: string, page = 0, size = 20): Promise<CommentPage> {
    return apiClient.get<CommentPage>(
      `/catalog/listings/${encodeURIComponent(listingId)}/comments${pageQuery(page, size)}`,
    );
  },
  create(listingId: string, body: string): Promise<CommentView> {
    return apiClient.post<CommentView>(`/listings/${encodeURIComponent(listingId)}/comments`, { body });
  },
  edit(id: string, body: string, version: number): Promise<CommentView> {
    return apiClient.request<CommentView>(`/comments/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      body: { body, version },
    });
  },
  remove(id: string): Promise<void> {
    return apiClient.request<void>(`/comments/${encodeURIComponent(id)}`, { method: 'DELETE' });
  },
  moderateDelete(
    id: string,
    input: { reasonCode: CommentReasonCode; notes?: string },
  ): Promise<{ commentId: string; deletedAt: string }> {
    return apiClient.post<{ commentId: string; deletedAt: string }>(
      `/moderation/comments/${encodeURIComponent(id)}/delete`,
      input,
    );
  },
};
