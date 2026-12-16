import { useState } from 'react';
import { Button } from '../../components/ui/Button';
import { Dialog } from '../../components/ui/Dialog';
import { formatMoneyMinor } from '../../lib/errors';

export interface BuyNowButtonProps {
  listingTitle: string;
  amountMinor: number;
  disabled?: boolean;
  onBuy: () => Promise<void>;
}

/**
 * Buy-now action with the mandatory confirmation dialog (RULE-707, AC-078).
 */
export function BuyNowButton({ listingTitle, amountMinor, disabled = false, onBuy }: BuyNowButtonProps) {
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const label = `Buy now for ${formatMoneyMinor(amountMinor)}`;

  async function confirm() {
    setBusy(true);
    try {
      await onBuy();
      setOpen(false);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <Button variant="secondary" className="w-full" disabled={disabled} onClick={() => setOpen(true)}>
        {label}
      </Button>
      <Dialog
        open={open}
        onOpenChange={setOpen}
        title="Buy now"
        description={`Buy ${listingTitle} for ${formatMoneyMinor(amountMinor)}. The auction closes immediately and other bids are outbid.`}
        footer={
          <>
            <Button variant="secondary" onClick={() => setOpen(false)}>
              Cancel
            </Button>
            <Button busy={busy} onClick={() => void confirm()}>
              {label}
            </Button>
          </>
        }
      />
    </>
  );
}
