import { useEffect, useState } from 'react';
import { ConfirmDialog } from '../../components/ui/ConfirmDialog';

export interface ErasureDialogProps {
  open: boolean;
  busy: boolean;
  onOpenChange: (open: boolean) => void;
  onConfirm: () => void;
}

const ACKNOWLEDGEMENT =
  'I understand my account enters a 30-day grace period and that my personal data will be anonymized afterwards.';

export function ErasureDialog({ open, busy, onOpenChange, onConfirm }: ErasureDialogProps) {
  const [acknowledged, setAcknowledged] = useState(false);

  useEffect(() => {
    if (open) {
      setAcknowledged(false);
    }
  }, [open]);

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Request account deletion?"
      description="Your account enters a 30-day grace period. You can cancel during that time. After 30 days your personal data is anonymized, your listings are archived and your images are deleted. Orders and payment records are kept under a pseudonymous id."
      confirmLabel="Request deletion"
      destructive
      busy={busy}
      confirmDisabled={!acknowledged}
      preventOutsideClose
      onConfirm={onConfirm}
    >
      <div className="space-y-3 text-sm">
        <p>
          During the grace period you can cancel the deletion and keep your account. After anonymization the action
          cannot be undone.
        </p>
        <label className="flex items-start gap-3">
          <input
            type="checkbox"
            className="focus-ring mt-1 h-5 w-5 rounded-sm border border-border-control"
            checked={acknowledged}
            onChange={(event) => setAcknowledged(event.target.checked)}
          />
          <span>{ACKNOWLEDGEMENT}</span>
        </label>
      </div>
    </ConfirmDialog>
  );
}
