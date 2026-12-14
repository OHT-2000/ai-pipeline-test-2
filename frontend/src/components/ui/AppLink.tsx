import { forwardRef, type AnchorHTMLAttributes } from 'react';
import { Link, type LinkProps } from 'react-router-dom';
import { cn } from '../../lib/cn';

export const AppLink = forwardRef<HTMLAnchorElement, LinkProps>(function AppLink(
  { className, ...props },
  ref,
) {
  return <Link ref={ref} className={cn('focus-ring rounded-sm', className)} {...props} />;
});

export const ExternalLink = forwardRef<HTMLAnchorElement, AnchorHTMLAttributes<HTMLAnchorElement>>(
  function ExternalLink({ className, children, ...props }, ref) {
    return (
      <a ref={ref} className={cn('focus-ring rounded-sm', className)} {...props}>
        {children}
      </a>
    );
  },
);
