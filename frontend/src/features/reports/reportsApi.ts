import { apiClient } from '../../lib/apiClient';
import type { ReasonCode, ReportCreated } from '../moderation/moderationTypes';

export interface CreateReportInput {
  listingId: string;
  reasonCode: ReasonCode | '';
  details?: string;
}

export const reportsApi = {
  create(input: CreateReportInput): Promise<ReportCreated> {
    const details = input.details?.trim();
    return apiClient.post<ReportCreated>('/reports', {
      listingId: input.listingId,
      reasonCode: input.reasonCode,
      details: details && details.length > 0 ? details : undefined,
    });
  },
};
