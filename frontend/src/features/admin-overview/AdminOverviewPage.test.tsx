import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import { renderApp } from '../../test/render';
import type { Session } from '../../lib/auth';

const session: Session = {
  user: { id: 'admin-1', displayName: 'Ada Admin', roles: ['USER', 'ADMIN'] },
  accessToken: 'access-admin',
};

describe('admin overview (AC-175, FR-409)', () => {
  it('links to every admin surface without showing personal data', async () => {
    renderApp(['/admin'], { session });

    expect(await screen.findByRole('heading', { level: 1, name: 'Admin' })).toBeInTheDocument();
    for (const [label, href] of [
      ['Users', '/admin/users'],
      ['Categories', '/admin/categories'],
      ['Banners', '/admin/banners'],
      ['Metrics', '/admin/metrics'],
      ['Audit log', '/admin/audit'],
      ['Privacy requests', '/admin/privacy'],
    ]) {
      expect(screen.getByRole('link', { name: new RegExp(`^${label}`) })).toHaveAttribute('href', href);
    }
    expect(screen.queryByText(/@example\.test/)).not.toBeInTheDocument();
  });
});
