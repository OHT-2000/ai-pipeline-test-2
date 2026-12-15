import { apiClient } from '../../lib/apiClient';
import type { CatalogDetail, CatalogPage, CatalogSearchParams } from './catalogTypes';

function queryString(params: CatalogSearchParams): string {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') {
      query.set(key, value);
    }
  }
  const text = query.toString();
  return text ? `?${text}` : '';
}

export const catalogApi = {
  search(params: CatalogSearchParams): Promise<CatalogPage> {
    return apiClient.get<CatalogPage>(`/catalog/listings${queryString(params)}`);
  },
  detail(id: string): Promise<CatalogDetail> {
    return apiClient.get<CatalogDetail>(`/catalog/listings/${encodeURIComponent(id)}`);
  },
};
