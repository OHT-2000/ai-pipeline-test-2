import { forwardRef, type InputHTMLAttributes } from 'react';
import { cn } from '../../lib/cn';

export interface InputProps extends InputHTMLAttributes<HTMLInputElement> {
  invalid?: boolean;
}

export const Input = forwardRef<HTMLInputElement, InputProps>(function Input(
  { className, invalid = false, ...props },
  ref,
) {
  return (
    <input
      ref={ref}
      aria-invalid={invalid || undefined}
      className={cn(
        'min-h-control w-full rounded-sm border bg-surface px-3 py-2 text-base text-text placeholder:text-text-muted',
        invalid ? 'border-danger' : 'border-border-control',
        'focus-ring disabled:cursor-not-allowed disabled:bg-surface-muted disabled:text-text-muted',
        className,
      )}
      {...props}
    />
  );
});
