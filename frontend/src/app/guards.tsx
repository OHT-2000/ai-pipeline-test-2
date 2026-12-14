import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from '../lib/auth';
import { currentReturnTo, loginPathFor } from '../lib/returnTo';
import { NoAccessPage } from '../components/pages/NoAccessPage';
import type { Role } from '../lib/roles';

export function RequireAuth({ children }: { children: ReactNode }) {
  const { isAuthenticated } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {
    return <Navigate to={loginPathFor(currentReturnTo(location))} replace />;
  }
  return <>{children}</>;
}

export function RequireRole({ role, children }: { role: Role; children: ReactNode }) {
  const { isAuthenticated, hasRole } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {
    return <Navigate to={loginPathFor(currentReturnTo(location))} replace />;
  }
  if (!hasRole(role)) {
    return <NoAccessPage />;
  }
  return <>{children}</>;
}
