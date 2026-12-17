import { apiClient } from '../../lib/apiClient';

export interface MetricPoint {
  date: string;
  value: number;
}

export interface MetricSeries {
  name: string;
  points: MetricPoint[];
}

export interface MetricsResponse {
  from: string;
  to: string;
  metrics: MetricSeries[];
}

export interface AuditEntry {
  id: number;
  time: string;
  actorId: string | null;
  actorRoles: string | null;
  action: string;
  targetType: string | null;
  targetId: string | null;
  reasonCode: string | null;
  correlationId: string | null;
}

export interface AuditPage {
  content: AuditEntry[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface AuditFilters {
  targetType?: string;
  targetId?: string;
  actorId?: string;
  page?: number;
  size?: number;
}

export const adminMetricsApi = {
  metrics(from: string, to: string): Promise<MetricsResponse> {
    const params = new URLSearchParams({ from, to });
    return apiClient.get<MetricsResponse>(`/admin/metrics?${params.toString()}`);
  },
  audit(filters: AuditFilters): Promise<AuditPage> {
    const params = new URLSearchParams();
    if (filters.targetType) params.set('targetType', filters.targetType);
    if (filters.targetId) params.set('targetId', filters.targetId);
    if (filters.actorId) params.set('actorId', filters.actorId);
    params.set('page', String(filters.page ?? 0));
    params.set('size', String(filters.size ?? 20));
    return apiClient.get<AuditPage>(`/admin/audit?${params.toString()}`);
  },
};
