import type { ReactNode } from 'react';

export interface PlaceholderPageProps {
  title: string;
  description: string;
  children?: ReactNode;
}

export function PlaceholderPage({ title, description, children }: PlaceholderPageProps) {
  return (
    <div className="flex flex-col gap-4">
      <h1 className="text-3xl">{title}</h1>
      <p className="max-w-prose text-base text-text">{description}</p>
      {children}
    </div>
  );
}
