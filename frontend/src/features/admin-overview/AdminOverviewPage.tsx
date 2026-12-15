import { Link } from 'react-router-dom';

const LINKS = [
  { to: '/admin/users', title: 'Users', description: 'Search users and manage moderator and admin roles.' },
  { to: '/admin/categories', title: 'Categories', description: 'Create, reorder and deactivate catalog categories.' },
  { to: '/admin/banners', title: 'Banners', description: 'Manage promotional banners.' },
  { to: '/admin/metrics', title: 'Metrics', description: 'Review business metrics.' },
  { to: '/admin/audit', title: 'Audit log', description: 'Review privileged actions.' },
  { to: '/admin/privacy', title: 'Privacy requests', description: 'Handle privacy and erasure requests.' },
];

export function AdminOverviewPage() {
  return (
    <section className="space-y-6">
      <header className="space-y-2">
        <h1>Admin</h1>
        <p className="text-text-muted">Administration surfaces for this marketplace.</p>
      </header>
      <ul className="grid gap-4 tablet:grid-cols-2 desktop:grid-cols-3">
        {LINKS.map((item) => (
          <li key={item.to}>
            <Link
              to={item.to}
              className="focus-ring block h-full rounded-md border border-border bg-surface p-5 no-underline hover:bg-surface-muted"
            >
              <span className="block text-lg font-semibold text-text">{item.title}</span>
              <span className="mt-1 block text-sm text-text-muted">{item.description}</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
