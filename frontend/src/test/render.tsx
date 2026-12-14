import type { ReactElement, ReactNode } from 'react';
import { render, type RenderResult } from '@testing-library/react';
import { MemoryRouter, useLocation, useRoutes, type Location } from 'react-router-dom';
import { createAppRoutes } from '../app/routes';
import type { Session } from '../lib/auth';
import { ThemeProvider } from '../lib/theme';
import { ToastProvider } from '../components/feedback/Toast';

function AppRoutes({ initialSession }: { initialSession: Session | null }) {
  return useRoutes(createAppRoutes({ initialSession }));
}

export interface AppRenderResult extends RenderResult {
  getLocation: () => Location;
}

export function renderApp(
  initialEntries: string[] = ['/'],
  options: { session?: Session | null } = {},
): AppRenderResult {
  const locationRef: { current: Location } = {
    current: {
      pathname: '/',
      search: '',
      hash: '',
      state: null,
      key: 'initial',
    },
  };

  function LocationProbe() {
    locationRef.current = useLocation();
    return null;
  }

  const result = render(
    <MemoryRouter initialEntries={initialEntries}>
      <AppRoutes initialSession={options.session ?? null} />
      <LocationProbe />
    </MemoryRouter>,
  );

  return { ...result, getLocation: () => locationRef.current };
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
