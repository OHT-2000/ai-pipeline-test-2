import { Children, cloneElement, isValidElement, type ReactElement, type ReactNode } from 'react';
import { AlertCircle } from 'lucide-react';

export interface FormFieldProps {
  id: string;
  label: string;
  help?: string;
  error?: string;
  required?: boolean;
  optional?: boolean;
  children: ReactNode;
}

export function fieldDescriptionIds(id: string, options: { help?: string; error?: string }): string | undefined {
  const ids = [options.help ? `${id}-help` : null, options.error ? `${id}-error` : null].filter(Boolean);
  return ids.length > 0 ? ids.join(' ') : undefined;
}

export function FormField({
  id,
  label,
  help,
  error,
  required = false,
  optional = false,
  children,
}: FormFieldProps) {
  const control = required
    ? Children.map(children, (child) =>
        isValidElement(child)
          ? cloneElement(child as ReactElement<{ 'aria-required'?: boolean }>, {
              'aria-required': true,
            })
          : child,
      )
    : children;

  return (
    <div className="flex flex-col gap-1">
      <label htmlFor={id} className="text-sm font-medium text-text">
        {label}
        {required ? <span className="ml-1 text-text-muted">(Required)</span> : null}
        {optional ? <span className="ml-1 text-text-muted">(Optional)</span> : null}
      </label>
      {help ? (
        <p id={`${id}-help`} className="text-sm text-text-muted">
          {help}
        </p>
      ) : null}
      {control}
      {error ? (
        <p id={`${id}-error`} className="flex items-center gap-1 text-sm font-medium text-danger">
          <AlertCircle aria-hidden="true" className="h-4 w-4" />
          {error}
        </p>
      ) : null}
    </div>
  );
}
