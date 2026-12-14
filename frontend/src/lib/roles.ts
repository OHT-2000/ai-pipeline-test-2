export const ROLES = ['USER', 'SELLER', 'MODERATOR', 'ADMIN'] as const;

export type Role = (typeof ROLES)[number];

const ROLE_RANK: Record<Role, number> = {
  USER: 0,
  SELLER: 1,
  MODERATOR: 2,
  ADMIN: 3,
};

export function isRole(value: string): value is Role {
  return (ROLES as readonly string[]).includes(value);
}

export function normalizeRoles(values: readonly string[]): Role[] {
  const seen = new Set<Role>();
  for (const value of values) {
    if (isRole(value)) {
      seen.add(value);
    }
  }
  return ROLES.filter((role) => seen.has(role));
}

export function highestRole(roles: readonly string[]): Role {
  return normalizeRoles(roles).reduce<Role>(
    (highest, role) => (ROLE_RANK[role] > ROLE_RANK[highest] ? role : highest),
    'USER',
  );
}

export function hasRole(roles: readonly string[], required: Role): boolean {
  return normalizeRoles(roles).some((role) => ROLE_RANK[role] >= ROLE_RANK[required]);
}
