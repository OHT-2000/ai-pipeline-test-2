import { apiClient } from '../../lib/apiClient';
import { authStore } from '../../lib/authStore';
import { ApiError, problemToApiError, type ProblemDocument } from '../../lib/errors';

export type PrivacyRequestType = 'EXPORT' | 'ERASURE';
export type PrivacyRequestStatus =
  | 'REQUESTED'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'DEFERRED'
  | 'FAILED';

export interface PrivacyRequestView {
  requestId: string;
  type: PrivacyRequestType;
  status: PrivacyRequestStatus;
  requestedAt: string;
  completedAt: string | null;
  cancelledAt: string | null;
  graceEndsAt: string | null;
  deferralReason: string | null;
  deferredUntil: string | null;
  downloadExpiresAt: string | null;
  downloadAvailable: boolean;
  downloadExpired: boolean;
}

export interface AdminPrivacyRequest {
  id: string;
  userId: string;
  type: PrivacyRequestType;
  status: PrivacyRequestStatus;
  requestedAt: string;
  completedAt: string | null;
  cancelledAt: string | null;
  graceEndsAt: string | null;
  deferralReason: string | null;
  updatedAt: string;
}

export interface AdminPrivacyPage {
  content: AdminPrivacyRequest[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface AdminPrivacyFilters {
  type?: string;
  status?: string;
  page?: number;
  size?: number;
}

async function download(path: string): Promise<Blob> {
  const token = authStore.getAccessToken();
  const response = await fetch(`/api/v1${path}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
  if (!response.ok) {
    let problem: ProblemDocument = {};
    try {
      problem = (await response.json()) as ProblemDocument;
    } catch {
      problem = {};
    }
    throw problemToApiError(problem, response.status);
  }
  return response.blob();
}

export const privacyApi = {
  listMine(): Promise<PrivacyRequestView[]> {
    return apiClient.get<PrivacyRequestView[]>('/me/privacy/requests');
  },
  requestExport(): Promise<{ requestId: string; status: string }> {
    return apiClient.post('/me/privacy/exports', {});
  },
  requestErasure(): Promise<{
    requestId: string;
    status: string;
    graceEndsAt: string;
    deferralReason: string | null;
    deferredUntil: string | null;
  }> {
    return apiClient.post('/me/privacy/erasure', {});
  },
  cancelErasure(): Promise<{ status: string }> {
    return apiClient.post('/me/privacy/erasure/cancel', {});
  },
  downloadExport(requestId: string): Promise<Blob> {
    return download(`/me/privacy/exports/${encodeURIComponent(requestId)}/download`);
  },
  adminList(filters: AdminPrivacyFilters): Promise<AdminPrivacyPage> {
    const params = new URLSearchParams();
    if (filters.type) params.set('type', filters.type);
    if (filters.status) params.set('status', filters.status);
    params.set('page', String(filters.page ?? 0));
    params.set('size', String(filters.size ?? 20));
    return apiClient.get<AdminPrivacyPage>(`/admin/privacy/requests?${params.toString()}`);
  },
  adminUpdate(id: string, status: 'COMPLETED' | 'CANCELLED'): Promise<AdminPrivacyRequest> {
    return apiClient.request<AdminPrivacyRequest>(`/admin/privacy/requests/${encodeURIComponent(id)}`, {
      method: 'PATCH',
      body: { status },
    });
  },
};

export function isPrivacyExpiredDownload(error: unknown): error is ApiError {
  return error instanceof ApiError && error.status === 410;
}
