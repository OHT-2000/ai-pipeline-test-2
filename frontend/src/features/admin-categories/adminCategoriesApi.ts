import { apiClient } from '../../lib/apiClient';

export interface Category {
  id: string;
  slug: string;
  name: string;
  sortOrder: number;
  active: boolean;
}

export interface CategoryInput {
  slug?: string;
  name: string;
  sortOrder: number;
  active?: boolean;
}

export const adminCategoriesApi = {
  list(): Promise<Category[]> {
    return apiClient.get<Category[]>('/admin/categories');
  },
  create(input: CategoryInput): Promise<Category> {
    return apiClient.post<Category>('/admin/categories', input);
  },
  update(id: string, input: CategoryInput): Promise<Category> {
    return apiClient.request<Category>(`/admin/categories/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: input,
    });
  },
  remove(id: string): Promise<void> {
    return apiClient.request<void>(`/admin/categories/${encodeURIComponent(id)}`, { method: 'DELETE' });
  },
};
