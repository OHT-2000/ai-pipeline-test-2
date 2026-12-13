import { AppLink } from '../ui/AppLink';

const FOOTER_LINKS = [
  { to: '/', label: 'Home' },
  { to: '/catalog', label: 'Catalog' },
  { to: '/help', label: 'Help/FAQ' },
  { to: '/privacy', label: 'Privacy' },
  { to: '/terms', label: 'Terms' },
  { to: '/accessibility', label: 'Accessibility statement' },
];

export function Footer() {
  return (
    <footer className="border-t border-border bg-surface-sunken">
      <div className="mx-auto flex max-w-container flex-col gap-4 px-4 py-8 desktop:px-6">
        <nav aria-label="Footer">
          <ul className="flex list-none flex-col gap-2 p-0 tablet:flex-row tablet:flex-wrap tablet:gap-6">
            {FOOTER_LINKS.map((link) => (
              <li key={link.to}>
                <AppLink to={link.to} className="inline-flex min-h-control items-center text-sm">
                  {link.label}
                </AppLink>
              </li>
            ))}
          </ul>
        </nav>
        <p className="text-sm font-medium text-text">
          Payments are simulated in this demonstration. No money moves.
        </p>
        <p className="text-sm text-text-muted">
          Light and dark themes are available from the header.
        </p>
      </div>
    </footer>
  );
}
