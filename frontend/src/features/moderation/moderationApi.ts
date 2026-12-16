import { apiClient } from '../../lib/apiClient';
import { ApiError } from '../../lib/errors';
import type {
  ListingStatusResult,
  ModerationActionPage,
  ReasonCode,
  ReportPage,
  ReportSummary,
  ResolutionOutcome,
  UserStatusResult,
} from './moderationTypes';

export interface ReportFilters {
  status?: string;
  page?: number;
  size?: number;
}

export interface ActionFilters {
  targetType?: string;
  targetId?: string;
  page?: number;
  size?: number;
}

function pageParams(page = 0, size = 20): URLSearchParams {
  const params = new URLSearchParams();
  params.set('page', String(page));
  params.set('size', String(size));
  return params;
}

export const moderationApi = {
  listReports(filters: ReportFilters = {}): Promise<ReportPage> {
    const params = pageParams(filters.page, filters.size);
    params.set('status', filters.status ?? 'OPEN');
    return apiClient.get<ReportPage>(`/moderation/reports?${params.toString()}`);
  },
  async getReport(id: string): Promise<ReportSummary> {
    const params = pageParams(0, 1);
    params.set('id', id);
    const page = await apiClient.get<ReportPage>(`/moderation/reports?${params.toString()}`);
    const report = page.content[0];
    if (!report) {
      throw new ApiError({ code: 'MARKETPLACE_NOT_FOUND', status: 404 });
    }
    return report;
  },
  resolveReport(
    id: string,
    input: { outcome: ResolutionOutcome; notes?: string },
  ): Promise<ReportSummary> {
    return apiClient.post<ReportSummary>(`/moderation/reports/${encodeURIComponent(id)}/resolve`, input);
  },
  hideListing(id: string, input: { reasonCode: ReasonCode; notes?: string }): Promise<ListingStatusResult> {
    return apiClient.post<ListingStatusResult>(
      `/moderation/listings/${encodeURIComponent(id)}/hide`,
      input,
    );
  },
  restoreListing(id: string, input: { notes?: string } = {}): Promise<ListingStatusResult> {
    return apiClient.post<ListingStatusResult>(
      `/moderation/listings/${encodeURIComponent(id)}/restore`,
      input,
    );
  },
  suspendUser(id: string, input: { reasonCode: ReasonCode; notes?: string }): Promise<UserStatusResult> {
    return apiClient.post<UserStatusResult>(`/moderation/users/${encodeURIComponent(id)}/suspend`, input);
  },
  unsuspendUser(id: string, input: { notes?: string } = {}): Promise<UserStatusResult> {
    return apiClient.post<UserStatusResult>(`/moderation/users/${encodeURIComponent(id)}/unsuspend`, input);
  },
  listActions(filters: ActionFilters = {}): Promise<ModerationActionPage> {
    const params = pageParams(filters.page, filters.size);
    if (filters.targetType) {
      params.set('targetType', filters.targetType);
    }
    if (filters.targetId) {
      params.set('targetId', filters.targetId);
    }
    return apiClient.get<ModerationActionPage>(`/moderation/actions?${params.toString()}`);
  },
};
