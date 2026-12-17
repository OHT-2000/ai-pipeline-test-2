import { apiClient } from '../../lib/apiClient';
import { authStore } from '../../lib/authStore';
import { ApiError, problemToApiError, type ProblemDocument } from '../../lib/errors';
import type {
  BannerAdminView,
  BannerInput,
  BannerPage,
  BannerSlotName,
  BannerStatistic,
  MediaUploadResult,
  PublicBanner,
} from './bannerTypes';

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

async function upload(file: File): Promise<MediaUploadResult> {
  const form = new FormData();
  form.append('file', file);
  form.append('purpose', 'BANNER');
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
  return (await response.json()) as MediaUploadResult;
}

export const bannersApi = {
  list(slot: BannerSlotName): Promise<PublicBanner[]> {
    return apiClient.get<PublicBanner[]>(`/banners${pageQuery({ slot })}`, { skipAuth: true });
  },
  impression(id: string): Promise<void> {
    return apiClient.post<void>(`/banners/${encodeURIComponent(id)}/impression`, {}, { skipAuth: true });
  },
  adminList(active: string, page: number, size = 20): Promise<BannerPage> {
    return apiClient.get<BannerPage>(`/admin/banners${pageQuery({ active, page, size })}`);
  },
  async get(id: string): Promise<BannerAdminView> {
    const size = 100;
    for (let page = 0; ; page += 1) {
      const result = await bannersApi.adminList('', page, size);
      const found = result.content.find((banner) => banner.id === id);
      if (found) {
        return found;
      }
      if (page + 1 >= result.totalPages) {
        throw new ApiError({
          status: 404,
          code: 'MARKETPLACE_NOT_FOUND',
          message: 'Banner not found',
        });
      }
    }
  },
  create(input: BannerInput): Promise<BannerAdminView> {
    return apiClient.post<BannerAdminView>('/admin/banners', input);
  },
  update(id: string, version: number, input: BannerInput): Promise<BannerAdminView> {
    return apiClient.request<BannerAdminView>(
      `/admin/banners/${encodeURIComponent(id)}${pageQuery({ version })}`,
      { method: 'PUT', body: input },
    );
  },
  remove(id: string): Promise<void> {
    return apiClient.request<void>(`/admin/banners/${encodeURIComponent(id)}`, { method: 'DELETE' });
  },
  stats(id: string, from: string, to: string): Promise<BannerStatistic[]> {
    return apiClient.get<BannerStatistic[]>(
      `/admin/banners/${encodeURIComponent(id)}/stats${pageQuery({ from, to })}`,
    );
  },
  upload,
};
