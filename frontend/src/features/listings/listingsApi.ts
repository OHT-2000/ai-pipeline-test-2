import { apiClient } from '../../lib/apiClient';
import { authStore } from '../../lib/authStore';
import { problemToApiError, type ProblemDocument } from '../../lib/errors';
import type {
  Category,
  ListingDraft,
  ListingManageView,
  ListingPage,
  MediaUpload,
} from './listingTypes';

function pageQuery(params: Record<string, string | number | undefined>): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') {
      query.set(key, String(value));
    }
  }
  const text = query.toString();
  return text ? `?${text}` : '';
}

async function upload(file: File): Promise<MediaUpload> {
  const form = new FormData();
  form.append('file', file);
  form.append('purpose', 'LISTING');
  const token = authStore.getAccessToken();
  const response = await fetch('/api/v1/media/uploads', {
    method: 'POST',
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    body: form,
  });
  if (!response.ok) {
    let problem: ProblemDocument = {};
    try {
      problem = (await response.json()) as ProblemDocument;
    } catch {
      problem = {};
    }
    const retryAfter = Number.parseInt(response.headers.get('Retry-After') ?? '', 10);
    throw problemToApiError(
      problem,
      response.status,
      response.headers.get('X-Correlation-Id') ?? undefined,
      Number.isFinite(retryAfter) ? retryAfter : undefined,
    );
  }
  return (await response.json()) as MediaUpload;
}

export const listingsApi = {
  categories(): Promise<Category[]> {
    return apiClient.get<Category[]>('/categories', { skipAuth: true });
  },
  mine(status: string, page: number, size = 20): Promise<ListingPage> {
    return apiClient.get<ListingPage>(
      `/listings/mine${pageQuery({ status, page, size })}`,
    );
  },
  manage(id: string): Promise<ListingManageView> {
    return apiClient.get<ListingManageView>(`/listings/${id}/manage`);
  },
  create(draft: ListingDraft): Promise<ListingManageView> {
    return apiClient.post<ListingManageView>('/listings', draft);
  },
  update(id: string, version: number, draft: ListingDraft): Promise<ListingManageView> {
    return apiClient.request<ListingManageView>(`/listings/${id}?version=${version}`, {
      method: 'PUT',
      body: draft,
    });
  },
  publish(id: string, version: number): Promise<ListingManageView> {
    return apiClient.post<ListingManageView>(`/listings/${id}/publish`, { version });
  },
  archive(id: string, version: number): Promise<ListingManageView> {
    return apiClient.post<ListingManageView>(`/listings/${id}/archive`, { version });
  },
  remove(id: string): Promise<void> {
    return apiClient.request<void>(`/listings/${id}`, { method: 'DELETE' });
  },
  upload,
  attachImage(id: string, mediaId: string, primary = false): Promise<ListingManageView> {
    return apiClient.post<ListingManageView>(`/listings/${id}/images`, { mediaId, primary });
  },
  reorderImage(id: string, imageId: string, position: number): Promise<ListingManageView> {
    return apiClient.request<ListingManageView>(`/listings/${id}/images/${imageId}`, {
      method: 'PATCH',
      body: { position },
    });
  },
  removeImage(id: string, imageId: string): Promise<ListingManageView> {
    return apiClient.request<ListingManageView>(`/listings/${id}/images/${imageId}`, {
      method: 'DELETE',
    });
  },
};
