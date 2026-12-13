import { NavLink } from 'react-router-dom';
import { useAuth } from '../../lib/auth';
import { cn } from '../../lib/cn';

interface NavItem {
  to: string;
  label: string;
  authenticatedOnly?: boolean;
  minimumRole?: 'USER' | 'SELLER' | 'MODERATOR' | 'ADMIN';
}

const NAV_ITEMS: NavItem[] = [
  { to: '/catalog', label: 'Browse' },
  { to: '/orders', label: 'Orders', authenticatedOnly: true, minimumRole: 'USER' },
  { to: '/inquiries', label: 'Inquiries', authenticatedOnly: true, minimumRole: 'USER' },
  { to: '/sell', label: 'Sell', authenticatedOnly: true, minimumRole: 'SELLER' },
  { to: '/moderation', label: 'Moderation', authenticatedOnly: true, minimumRole: 'MODERATOR' },
  { to: '/admin', label: 'Admin', authenticatedOnly: true, minimumRole: 'ADMIN' },
];

export function visibleNavItems(isAuthenticated: boolean, hasRole: (role: 'USER' | 'SELLER' | 'MODERATOR' | 'ADMIN') => boolean): NavItem[] {
  return NAV_ITEMS.filter((item) => {
    if (item.authenticatedOnly && !isAuthenticated) {
      return false;
    }
    if (item.minimumRole && !hasRole(item.minimumRole)) {
      return false;
    }
    return true;
  });
}

export function PrimaryNav({ variant = 'desktop' }: { variant?: 'desktop' | 'drawer' }) {
  const { isAuthenticated, hasRole } = useAuth();
  const items = visibleNavItems(isAuthenticated, hasRole);
  return (
    <ul
      className={cn(
        'flex list-none gap-1 p-0',
        variant === 'desktop' ? 'items-center' : 'flex-col gap-2',
      )}
    >
      {items.map((item) => (
        <li key={item.to}>
          <NavLink
            to={item.to}
            className={({ isActive }) =>
              cn(
                'focus-ring inline-flex min-h-control items-center rounded-sm px-3 text-sm font-medium no-underline',
                variant === 'drawer' && 'w-full',
                isActive ? 'bg-surface-muted text-primary' : 'text-text hover:bg-surface-muted',
              )
            }
          >
            {item.label}
          </NavLink>
        </li>
      ))}
    </ul>
  );
}
