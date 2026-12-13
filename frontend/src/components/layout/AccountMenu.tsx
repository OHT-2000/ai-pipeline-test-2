import * as DropdownMenu from '@radix-ui/react-dropdown-menu';
import { ChevronDown, LogOut, UserRound } from 'lucide-react';
import { useAuth } from '../../lib/auth';
import { AppLink } from '../ui/AppLink';

export function AccountMenu() {
  const { user, signOut } = useAuth();
  if (!user) {
    return null;
  }
  return (
    <DropdownMenu.Root>
      <DropdownMenu.Trigger
        aria-label="Account menu"
        className="focus-ring inline-flex min-h-control items-center gap-2 rounded-sm px-3 text-sm font-medium text-text hover:bg-surface-muted"
      >
        <UserRound aria-hidden="true" className="h-5 w-5" />
        <span className="hidden tablet:inline">Account</span>
        <ChevronDown aria-hidden="true" className="h-4 w-4" />
      </DropdownMenu.Trigger>
      <DropdownMenu.Portal>
        <DropdownMenu.Content
          align="end"
          sideOffset={6}
          className="z-dialog min-w-[14rem] rounded-md border border-border bg-surface-raised p-2 shadow-raised"
        >
          <DropdownMenu.Label className="px-3 py-2 text-sm text-text-muted">
            {user.displayName}
          </DropdownMenu.Label>
          <DropdownMenu.Item asChild>
            <AppLink
              to="/account"
              className="focus-ring flex min-h-control items-center gap-2 rounded-sm px-3 text-sm text-text no-underline data-[highlighted]:bg-surface-sunken data-[highlighted]:ring-2 data-[highlighted]:ring-inset data-[highlighted]:ring-focus"
            >
              <UserRound aria-hidden="true" className="h-4 w-4" />
              Account
            </AppLink>
          </DropdownMenu.Item>
          <DropdownMenu.Separator className="my-1 h-px bg-border" />
          <DropdownMenu.Item
            onSelect={() => signOut()}
            className="focus-ring flex min-h-control cursor-pointer items-center gap-2 rounded-sm px-3 text-sm text-text data-[highlighted]:bg-surface-sunken data-[highlighted]:ring-2 data-[highlighted]:ring-inset data-[highlighted]:ring-focus"
          >
            <LogOut aria-hidden="true" className="h-4 w-4" />
            Log out
          </DropdownMenu.Item>
        </DropdownMenu.Content>
      </DropdownMenu.Portal>
    </DropdownMenu.Root>
  );
}
