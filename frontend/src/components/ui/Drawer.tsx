import { useRef, type ReactNode } from 'react';
import * as RadixDialog from '@radix-ui/react-dialog';
import { X } from 'lucide-react';

export interface DrawerProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  children: ReactNode;
  closeLabel?: string;
  contentId?: string;
}

export function Drawer({ open, onOpenChange, title, children, closeLabel = 'Close menu', contentId }: DrawerProps) {
  const restoreFocusRef = useRef<HTMLElement | null>(null);

  return (
    <RadixDialog.Root open={open} onOpenChange={onOpenChange}>
      <RadixDialog.Portal>
        <RadixDialog.Overlay className="fixed inset-0 z-drawer bg-overlay" />
        <RadixDialog.Content
          id={contentId}
          aria-modal="true"
          aria-describedby={undefined}
          onOpenAutoFocus={() => {
            restoreFocusRef.current =
              document.activeElement instanceof HTMLElement ? document.activeElement : null;
          }}
          onCloseAutoFocus={(event) => {
            if (restoreFocusRef.current) {
              event.preventDefault();
              restoreFocusRef.current.focus();
              restoreFocusRef.current = null;
            }
          }}
          className="fixed inset-y-0 left-0 z-drawer flex w-80 max-w-[85vw] flex-col gap-4 overflow-y-auto border-r border-border bg-surface-raised p-6 shadow-raised"
        >
          <div className="flex items-center justify-between gap-4">
            <RadixDialog.Title className="text-lg font-semibold text-text">{title}</RadixDialog.Title>
            <RadixDialog.Close
              aria-label={closeLabel}
              className="focus-ring -m-2 inline-flex h-11 w-11 items-center justify-center rounded-sm text-text-muted hover:text-text"
            >
              <X aria-hidden="true" className="h-5 w-5" />
            </RadixDialog.Close>
          </div>
          {children}
        </RadixDialog.Content>
      </RadixDialog.Portal>
    </RadixDialog.Root>
  );
}
