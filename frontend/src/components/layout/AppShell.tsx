import { Outlet, useLocation } from 'react-router-dom';
import { useRouteFocus } from '../../lib/focus';
import { DependencyBanner } from '../feedback/DependencyBanner';
import { E2EProbes } from '../feedback/E2EProbes';
import { Footer } from './Footer';
import { Header } from './Header';
import { SkipLink } from './SkipLink';

const AUTH_ROUTES = ['/login', '/register', '/forgot-password', '/reset-password'];

export function AppShell() {
  const location = useLocation();
  useRouteFocus();
  const isAuthRoute = AUTH_ROUTES.includes(location.pathname);
  const stickyHeader = /^\/(catalog|listings)(\/|$)/.test(location.pathname);

  return (
    <div className="flex min-h-screen flex-col">
      <SkipLink />
      <Header sticky={stickyHeader && !isAuthRoute} />
      <DependencyBanner />
      <main id="main" tabIndex={-1} className="flex-1 focus:outline-none">
        <div className="mx-auto w-full max-w-container px-4 py-8 desktop:px-6">
          <E2EProbes />
          <Outlet />
        </div>
      </main>
      <Footer />
      <div id="route-announcer" role="status" aria-live="polite" className="sr-only" />
    </div>
  );
}
