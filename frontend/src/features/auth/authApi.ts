import { apiClient } from '../../lib/apiClient';
import type { Role } from '../../lib/roles';

export interface AuthUser {
  id: string;
  email: string;
  displayName: string;
  roles: Role[];
  status?: string;
}

export interface ErasureStatusView {
  requestId: string;
  status: string;
  graceEndsAt: string | null;
  deferralReason: string | null;
  deferredUntil: string | null;
}

export interface AuthResponse {
  user: AuthUser;
  accessToken: string;
  expiresInSeconds?: number;
  privacy?: ErasureStatusView | null;
}

export interface RegisterInput {
  email: string;
  password: string;
  displayName: string;
  phone?: string;
  city?: string;
  acceptedTerms: boolean;
  acceptedPrivacy: boolean;
  marketingOptIn: boolean;
  termsVersion: string;
  privacyVersion: string;
}

export interface ConsentView {
  type: string;
  documentVersion: string;
  grantedAt: string;
  revokedAt: string | null;
}

export interface ProfileView {
  id: string;
  email: string | null;
  displayName: string;
  phone: string | null;
  city: string | null;
  contactSharingEnabled: boolean;
  roles: Role[];
  status: string;
  createdAt: string;
  consents: ConsentView[];
}

export interface ProfilePatch {
  displayName?: string;
  phone?: string;
  city?: string;
  contactSharingEnabled?: boolean;
  marketingOptIn?: boolean;
}

const PUBLIC_REQUEST = { skipAuth: true, retryOnUnauthorized: false } as const;

export const authApi = {
  login(email: string, password: string): Promise<AuthResponse> {
    return apiClient.post<AuthResponse>('/auth/login', { email, password }, PUBLIC_REQUEST);
  },
  register(input: RegisterInput): Promise<AuthResponse> {
    return apiClient.post<AuthResponse>('/auth/register', input, PUBLIC_REQUEST);
  },
  refresh(): Promise<{ accessToken: string; expiresInSeconds: number }> {
    return apiClient.post('/auth/refresh', undefined, PUBLIC_REQUEST);
  },
  logout(): Promise<void> {
    return apiClient.post<void>('/auth/logout', undefined, PUBLIC_REQUEST);
  },
  requestPasswordReset(email: string): Promise<{ message: string }> {
    return apiClient.post('/auth/password-reset/request', { email }, PUBLIC_REQUEST);
  },
  confirmPasswordReset(token: string, newPassword: string): Promise<void> {
    return apiClient.post<void>('/auth/password-reset/confirm', { token, newPassword }, PUBLIC_REQUEST);
  },
  profile(): Promise<ProfileView> {
    return apiClient.get<ProfileView>('/me');
  },
  updateProfile(patch: ProfilePatch): Promise<ProfileView> {
    return apiClient.request<ProfileView>('/me', { method: 'PATCH', body: patch });
  },
  changePassword(currentPassword: string, newPassword: string): Promise<void> {
    return apiClient.request<void>('/me/password', {
      method: 'PUT',
      body: { currentPassword, newPassword },
      retryOnUnauthorized: false,
      suppressUnauthenticated: true,
    });
  },
  cancelErasure(): Promise<{ status: string }> {
    return apiClient.post<{ status: string }>('/me/privacy/erasure/cancel', {});
  },
};
