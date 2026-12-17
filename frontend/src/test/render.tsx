import type { ReactElement, ReactNode } from 'react';
import { render, type RenderResult } from '@testing-library/react';
import { createMemoryRouter, RouterProvider, type Location } from 'react-router-dom';
import { createAppRoutes } from '../app/routes';
import type { Session } from '../lib/auth';
import { ThemeProvider } from '../lib/theme';
import { ToastProvider } from '../components/feedback/Toast';

export interface AppRenderResult extends RenderResult {
  getLocation: () => Location;
}

export function renderApp(
  initialEntries: string[] = ['/'],
  options: { session?: Session | null } = {},
): AppRenderResult {
  const router = createMemoryRouter(createAppRoutes({ initialSession: options.session ?? null }), {
    initialEntries,
  });
  const result = render(<RouterProvider router={router} />);
  return { ...result, getLocation: () => router.state.location };
}

export function Providers({ children }: { children: ReactNode }) {
  return (
    <ThemeProvider>
      <ToastProvider>{children}</ToastProvider>
    </ThemeProvider>
  );
}

export function renderWithProviders(ui: ReactElement): RenderResult {
  return render(<Providers>{ui}</Providers>);
}
