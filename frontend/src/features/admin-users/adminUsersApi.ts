import { apiClient } from '../../lib/apiClient';

export interface AdminUser {
  id: string;
  email: string;
  displayName: string;
  roles: string[];
  status: string;
  createdAt: string;
  lastLoginAt: string | null;
}

export interface AdminUserPage {
  content: AdminUser[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface UserFilters {
  query?: string;
  role?: string;
  status?: string;
  page?: number;
  size?: number;
}

export const adminUsersApi = {
  list(filters: UserFilters): Promise<AdminUserPage> {
    const params = new URLSearchParams();
    if (filters.query) params.set('query', filters.query);
    if (filters.role) params.set('role', filters.role);
    if (filters.status) params.set('status', filters.status);
    params.set('page', String(filters.page ?? 0));
    params.set('size', String(filters.size ?? 20));
    return apiClient.get<AdminUserPage>(`/admin/users?${params.toString()}`);
  },
  grant(userId: string, role: 'MODERATOR' | 'ADMIN'): Promise<AdminUser> {
    return apiClient.post<AdminUser>(`/admin/users/${encodeURIComponent(userId)}/roles`, { role });
  },
  revoke(userId: string, role: 'MODERATOR' | 'ADMIN'): Promise<AdminUser> {
    return apiClient.request<AdminUser>(
      `/admin/users/${encodeURIComponent(userId)}/roles/${encodeURIComponent(role)}`,
      { method: 'DELETE' },
    );
  },
};
