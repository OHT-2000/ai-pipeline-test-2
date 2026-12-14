import { useEffect, useState } from 'react';
import { Menu, Store } from 'lucide-react';
import { useLocation } from 'react-router-dom';
import { useAuth } from '../../lib/auth';
import { cn } from '../../lib/cn';
import { AppLink } from '../ui/AppLink';
import { Button } from '../ui/Button';
import { Drawer } from '../ui/Drawer';
import { AccountMenu } from './AccountMenu';
import { PrimaryNav } from './PrimaryNav';
import { ThemeSwitch } from './ThemeSwitch';

export function Header({ sticky = false }: { sticky?: boolean }) {
  const { isAuthenticated, signOut } = useAuth();
  const location = useLocation();
  const [drawerOpen, setDrawerOpen] = useState(false);

  useEffect(() => {
    setDrawerOpen(false);
  }, [location.pathname]);

  return (
    <header
      className={cn(
        'border-b border-border bg-surface',
        sticky && 'sticky top-0 z-header shadow-sm',
      )}
    >
      <div className="mx-auto flex min-h-16 max-w-container flex-wrap items-center gap-2 px-4 py-2 desktop:px-6">
        <AppLink
          to="/"
          aria-label="Marketplace home"
          className="mr-2 inline-flex min-h-control items-center gap-2 text-lg font-semibold text-text no-underline"
        >
          <Store aria-hidden="true" className="h-6 w-6 text-primary" />
          <span>Marketplace</span>
        </AppLink>

        <nav aria-label="Primary" className="hidden tablet:block">
          <PrimaryNav />
        </nav>

        <div className="ml-auto flex items-center gap-1">
          <ThemeSwitch />
          {isAuthenticated ? (
            <AccountMenu />
          ) : (
            <div className="hidden items-center gap-2 tablet:flex">
              <AppLink
                to="/login"
                className="focus-ring inline-flex min-h-control items-center rounded-sm px-3 text-sm font-medium text-text no-underline hover:bg-surface-muted"
              >
                Log in
              </AppLink>
              <AppLink
                to="/register"
                className="focus-ring inline-flex min-h-control items-center rounded-sm bg-primary px-3 text-sm font-medium text-on-primary no-underline hover:bg-primary-hover"
              >
                Register
              </AppLink>
            </div>
          )}
          <button
            type="button"
            aria-label="Open menu"
            aria-expanded={drawerOpen}
            aria-controls="mobile-menu"
            onClick={() => setDrawerOpen(true)}
            className="focus-ring inline-flex h-11 w-11 items-center justify-center rounded-sm text-text hover:bg-surface-muted tablet:hidden"
          >
            <Menu aria-hidden="true" className="h-6 w-6" />
          </button>
        </div>
      </div>

      <Drawer open={drawerOpen} onOpenChange={setDrawerOpen} title="Menu" contentId="mobile-menu">
        <nav aria-label="Primary mobile">
          <PrimaryNav variant="drawer" />
        </nav>
        <div className="mt-2 flex flex-col gap-2 border-t border-border pt-4">
          {isAuthenticated ? (
            <>
              <AppLink
                to="/account"
                className="focus-ring inline-flex min-h-control items-center rounded-sm px-3 text-sm font-medium text-text no-underline hover:bg-surface-muted"
              >
                Account
              </AppLink>
              <AppLink
                to="/privacy"
                className="focus-ring inline-flex min-h-control items-center rounded-sm px-3 text-sm font-medium text-text no-underline hover:bg-surface-muted"
              >
                Privacy
              </AppLink>
              <Button variant="secondary" onClick={() => signOut()}>
                Log out
              </Button>
            </>
          ) : (
            <>
              <AppLink
                to="/login"
                className="focus-ring inline-flex min-h-control items-center rounded-sm px-3 text-sm font-medium text-text no-underline hover:bg-surface-muted"
              >
                Log in
              </AppLink>
              <AppLink
                to="/register"
                className="focus-ring inline-flex min-h-control items-center rounded-sm bg-primary px-3 text-sm font-medium text-on-primary no-underline hover:bg-primary-hover"
              >
                Register
              </AppLink>
            </>
          )}
        </div>
      </Drawer>
    </header>
  );
}
