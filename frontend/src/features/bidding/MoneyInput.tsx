import { forwardRef } from 'react';
import { AlertCircle } from 'lucide-react';
import { Input } from '../../components/ui/Input';

export interface MoneyInputProps {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  help?: string;
  error?: string;
  disabled?: boolean;
  required?: boolean;
}

/**
 * Parses a localized money string into minor units. Accepts "12", "12,50" and "12.50".
 */
export function parseAmountMinor(value: string): number | null {
  const cleaned = value.trim().replace(/\s|\u00a0/g, '').replace(',', '.');
  if (!/^\d+(\.\d{0,2})?$/.test(cleaned)) {
    return null;
  }
  const amount = Number.parseFloat(cleaned);
  if (!Number.isFinite(amount)) {
    return null;
  }
  return Math.round(amount * 100);
}

/**
 * Money field with a EUR suffix (component-library.md, MoneyInput).
 *
 * <p>The markup mirrors {@code FormField} so the label, help text and error stay associated with the
 * input while the EUR suffix sits inside the same control surface.
 */
export const MoneyInput = forwardRef<HTMLInputElement, MoneyInputProps>(function MoneyInput(
  { id, label, value, onChange, help, error, disabled = false, required = false },
  ref,
) {
  const describedBy = [help ? `${id}-help` : null, error ? `${id}-error` : null].filter(Boolean).join(' ');

  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium text-text">
        {label}
        {required ? <span className="ml-1 text-text-muted">(Required)</span> : null}
      </label>
      {help ? (
        <p id={`${id}-help`} className="text-sm text-text-muted">
          {help}
        </p>
      ) : null}
      <div className="relative">
        <Input
          ref={ref}
          id={id}
          value={value}
          onChange={(event) => onChange(event.target.value)}
          inputMode="decimal"
          autoComplete="off"
          required={required}
          aria-required={required || undefined}
          invalid={Boolean(error)}
          disabled={disabled}
          className="pr-10 tabular-nums"
          aria-describedby={describedBy === '' ? undefined : describedBy}
        />
        <span aria-hidden="true" className="pointer-events-none absolute right-3 top-3 text-text-muted">
          €
        </span>
      </div>
      {error ? (
        <p id={`${id}-error`} className="flex items-center gap-1 text-sm font-medium text-danger">
          <AlertCircle aria-hidden="true" className="h-4 w-4" />
          {error}
        </p>
      ) : null}
    </div>
  );
});
