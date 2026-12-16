import { apiClient } from '../../lib/apiClient';
import type { InquiryMessage, InquiryPage, InquiryRole, InquiryView } from './inquiryTypes';

export const inquiriesApi = {
  open(listingId: string): Promise<InquiryView> {
    return apiClient.post<InquiryView>('/inquiries', { listingId });
  },

  list(role: InquiryRole, page: number, size = 20): Promise<InquiryPage> {
    const params = new URLSearchParams({ role, page: String(page), size: String(size) });
    return apiClient.get<InquiryPage>(`/inquiries?${params.toString()}`);
  },

  detail(id: string): Promise<InquiryView> {
    return apiClient.get<InquiryView>(`/inquiries/${encodeURIComponent(id)}`);
  },

  send(id: string, body: string): Promise<InquiryMessage> {
    return apiClient.post<InquiryMessage>(`/inquiries/${encodeURIComponent(id)}/messages`, { body });
  },

  close(id: string): Promise<InquiryView> {
    return apiClient.post<InquiryView>(`/inquiries/${encodeURIComponent(id)}/close`, {});
  },
};
