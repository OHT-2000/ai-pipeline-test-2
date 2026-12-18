import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { apiClient } from './apiClient';
import { authApi, type AuthResponse, type AuthUser, type ErasureStatusView, type RegisterInput } from '../features/auth/authApi';
import { authStore } from './authStore';
import { hasRole as roleSatisfies, normalizeRoles, type Role } from './roles';
import { useToast } from '../components/feedback/Toast';

export interface SessionUser {
  id: string;
  email?: string;
  displayName: string;
  roles: Role[];
  status?: string;
}

export interface Session {
  user: SessionUser;
  accessToken: string;
  privacy?: ErasureStatusView | null;
}

interface StubSession {
  user?: { id?: unknown; displayName?: unknown; roles?: unknown; status?: unknown };
  accessToken?: unknown;
  privacy?: ErasureStatusView | null;
}

declare global {
  interface Window {
    __MARKETPLACE_TEST_SESSION__?: StubSession;
  }
}

interface AuthContextValue {
  session: Session | null;
  user: SessionUser | null;
  roles: Role[];
  isAuthenticated: boolean;
  hasRole: (required: Role) => boolean;
  login: (email: string, password: string) => Promise<SessionUser>;
  register: (input: RegisterInput) => Promise<void>;
  updateUser: (user: AuthUser) => void;
  signOut: (redirectTo?: string, notice?: { title: string; description?: string }) => void;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function readStubSession(): Session | null {
  if (import.meta.env.VITE_AUTH_STUB !== 'true' || typeof window === 'undefined') {
    return null;
  }
  const stub = window.__MARKETPLACE_TEST_SESSION__;
  if (!stub || !stub.user) {
    return null;
  }
  const roles = Array.isArray(stub.user.roles) ? normalizeRoles(stub.user.roles.filter((role) => typeof role === 'string')) : [];
  if (roles.length === 0) {
    return null;
  }
  return {
    user: {
      id: typeof stub.user.id === 'string' ? stub.user.id : 'stub-user',
      displayName: typeof stub.user.displayName === 'string' ? stub.user.displayName : 'Signed-in user',
      roles,
      status: typeof stub.user.status === 'string' ? stub.user.status : undefined,
    },
    accessToken: typeof stub.accessToken === 'string' ? stub.accessToken : 'stub-access-token',
    privacy: stub.privacy ?? null,
  };
}

function toSessionUser(user: { id: string; email?: string | null; displayName: string; roles: Role[]; status?: string }): SessionUser {
  return {
    id: user.id,
    email: user.email ?? undefined,
    displayName: user.displayName,
    roles: normalizeRoles(user.roles),
    status: user.status,
  };
}

export function AuthProvider({
  children,
  initialSession,
}: {
  children: ReactNode;
  initialSession?: Session | null;
}) {
  const [session, setSession] = useState<Session | null>(() =>
    initialSession !== undefined ? initialSession : readStubSession(),
  );
  const [pendingSignOut, setPendingSignOut] = useState(false);
  const navigate = useNavigate();
  const location = useLocation();
  const { showToast } = useToast();

  useLayoutEffect(() => {
    authStore.setAccessToken(session?.accessToken ?? null);
  }, [session]);

  const applyAuth = useCallback((auth: AuthResponse) => {
    authStore.setAccessToken(auth.accessToken);
    const user = toSessionUser(auth.user);
    setSession({ user, accessToken: auth.accessToken, privacy: auth.privacy ?? null });
    return user;
  }, []);

  const login = useCallback(
    async (email: string, password: string) => applyAuth(await authApi.login(email, password)),
    [applyAuth],
  );

  const register = useCallback(
    async (input: RegisterInput) => {
      applyAuth(await authApi.register(input));
    },
    [applyAuth],
  );

  const updateUser = useCallback((user: AuthUser) => {
    setSession((current) => (current ? { ...current, user: toSessionUser(user) } : current));
  }, []);

  const signOut = useCallback((redirectTo = '/', notice?: { title: string; description?: string }) => {
    showToast(notice ? { ...notice, variant: 'success' } : { title: 'Signed out', variant: 'success' });
    apiClient.reset();
    void authApi.logout().catch(() => undefined);
    setPendingSignOut(true);
    navigate(redirectTo, { replace: true });
  }, [navigate, showToast]);

  useEffect(() => {
    if (initialSession !== undefined || import.meta.env.VITE_AUTH_STUB === 'true') {
      return;
    }
    let cancelled = false;
    void (async () => {
      try {
        const refreshed = await authApi.refresh();
        if (!refreshed?.accessToken || cancelled) {
          return;
        }
        authStore.setAccessToken(refreshed.accessToken);
        const profile = await authApi.profile();
        if (!cancelled) {
          setSession({ user: toSessionUser(profile), accessToken: refreshed.accessToken });
        }
      } catch {
        if (!cancelled) {
          authStore.clear();
        }
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [initialSession]);

  // Clear the session only after the public home route is active, otherwise the
  // protected route guard races the sign-out navigation and redirects to login.
  useEffect(() => {
    if (pendingSignOut && (location.pathname === '/' || location.pathname === '/login')) {
      setPendingSignOut(false);
      setSession(null);
      authStore.clear();
    }
  }, [pendingSignOut, location.pathname]);

  const value = useMemo<AuthContextValue>(() => {
    const roles = session?.user.roles ?? [];
    return {
      session,
      user: session?.user ?? null,
      roles,
      isAuthenticated: session !== null,
      hasRole: (required: Role) => roleSatisfies(roles, required),
      login,
      register,
      updateUser,
      signOut,
    };
  }, [session, login, register, updateUser, signOut]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
