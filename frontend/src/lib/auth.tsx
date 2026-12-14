import { createContext, useCallback, useContext, useEffect, useLayoutEffect, useMemo, useState, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import { apiClient } from './apiClient';
import { authStore } from './authStore';
import { hasRole as roleSatisfies, normalizeRoles, type Role } from './roles';
import { useToast } from '../components/feedback/Toast';

export interface SessionUser {
  id: string;
  displayName: string;
  roles: Role[];
}

export interface Session {
  user: SessionUser;
  accessToken: string;
}

interface StubSession {
  user?: { id?: unknown; displayName?: unknown; roles?: unknown };
  accessToken?: unknown;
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
  signOut: () => void;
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
    },
    accessToken: typeof stub.accessToken === 'string' ? stub.accessToken : 'stub-access-token',
  };
}

export function AuthProvider({
  children,
  initialSession = null,
}: {
  children: ReactNode;
  initialSession?: Session | null;
}) {
  const [session, setSession] = useState<Session | null>(() => initialSession ?? readStubSession());
  const [pendingSignOut, setPendingSignOut] = useState(false);
  const navigate = useNavigate();
  const location = useLocation();
  const { showToast } = useToast();

  useLayoutEffect(() => {
    authStore.setAccessToken(session?.accessToken ?? null);
  }, [session]);

  const signOut = useCallback(() => {
    showToast({ title: 'Signed out', variant: 'success' });
    apiClient.reset();
    setPendingSignOut(true);
    navigate('/', { replace: true });
  }, [navigate, showToast]);

  // Clear the session only after the public home route is active, otherwise the
  // protected route guard races the sign-out navigation and redirects to login.
  useEffect(() => {
    if (pendingSignOut && location.pathname === '/') {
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
      signOut,
    };
  }, [session, signOut]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used inside AuthProvider');
  }
  return context;
}
