import type { RouteObject } from 'react-router-dom';
import { AppShell } from '../components/layout/AppShell';
import { NotFoundPage } from '../components/pages/NotFoundPage';
import { PlaceholderPage } from '../components/pages/PlaceholderPage';
import { RouteErrorPage } from '../components/feedback/RouteErrorPage';
import { HomePage } from '../features/home/HomePage';
import { CatalogPage } from '../features/catalog/CatalogPage';
import { ListingDetailPage } from '../features/listings/ListingDetailPage';
import { LoginPage } from '../features/auth/LoginPage';
import { RegisterPage } from '../features/auth/RegisterPage';
import { ForgotPasswordPage } from '../features/auth/ForgotPasswordPage';
import { ResetPasswordPage } from '../features/auth/ResetPasswordPage';
import { SellPage } from '../features/seller/SellPage';
import { AccountPage } from '../features/account/AccountPage';
import { OrdersPage } from '../features/orders/OrdersPage';
import { InquiriesPage } from '../features/inquiries/InquiriesPage';
import { ModerationPage } from '../features/moderation/ModerationPage';
import { AdminOverviewPage } from '../features/admin-overview/AdminOverviewPage';
import { UserListPage } from '../features/admin-users/UserListPage';
import { CategoryListPage } from '../features/admin-categories/CategoryListPage';
import { PrivacyPage } from '../features/privacy/PrivacyPage';
import { AccessibilityPage, HelpPage, TermsPage } from '../features/static/StaticPages';
import { RequireAuth, RequireRole } from './guards';
import { RootProviders } from './providers';
import type { Session } from '../lib/auth';

export interface AppRouteOptions {
  initialSession?: Session | null;
}

const placeholder = (title: string, description: string) => (
  <PlaceholderPage title={title} description={description} />
);

export function createAppRoutes({ initialSession }: AppRouteOptions = {}): RouteObject[] {
  return [
    {
      path: '/',
      element: <RootProviders initialSession={initialSession} />,
      errorElement: <RouteErrorPage />,
      children: [
        {
          element: <AppShell />,
          children: [
            { index: true, element: <HomePage /> },
            { path: 'catalog', element: <CatalogPage /> },
            { path: 'listings/:id', element: <ListingDetailPage /> },
            {
              path: 'listings/:id/report',
              element: (
                <RequireAuth>
                  {placeholder(
                    'Report a listing',
                    'Reporting a listing arrives with the moderation feature. This page is a shell placeholder.',
                  )}
                </RequireAuth>
              ),
            },
            { path: 'login', element: <LoginPage /> },
            { path: 'register', element: <RegisterPage /> },
            { path: 'forgot-password', element: <ForgotPasswordPage /> },
            { path: 'reset-password', element: <ResetPasswordPage /> },
            {
              path: 'sell',
              element: (
                <RequireRole role="SELLER">
                  <SellPage />
                </RequireRole>
              ),
            },
            {
              path: 'sell/new',
              element: (
                <RequireRole role="SELLER">
                  {placeholder(
                    'Create a listing',
                    'The listing editor arrives with the seller feature. This page is a shell placeholder.',
                  )}
                </RequireRole>
              ),
            },
            {
              path: 'sell/:id/edit',
              element: (
                <RequireRole role="SELLER">
                  {placeholder(
                    'Edit a listing',
                    'The listing editor arrives with the seller feature. This page is a shell placeholder.',
                  )}
                </RequireRole>
              ),
            },
            {
              path: 'account',
              element: (
                <RequireAuth>
                  <AccountPage />
                </RequireAuth>
              ),
            },
            {
              path: 'orders',
              element: (
                <RequireAuth>
                  <OrdersPage />
                </RequireAuth>
              ),
            },
            {
              path: 'orders/:id',
              element: (
                <RequireAuth>
                  {placeholder(
                    'Order',
                    'Order details arrive with the orders feature. This page is a shell placeholder.',
                  )}
                </RequireAuth>
              ),
            },
            {
              path: 'inquiries',
              element: (
                <RequireAuth>
                  <InquiriesPage />
                </RequireAuth>
              ),
            },
            {
              path: 'inquiries/:id',
              element: (
                <RequireAuth>
                  {placeholder(
                    'Conversation',
                    'Inquiry threads arrive with the inquiries feature. This page is a shell placeholder.',
                  )}
                </RequireAuth>
              ),
            },
            {
              path: 'moderation',
              element: (
                <RequireRole role="MODERATOR">
                  <ModerationPage />
                </RequireRole>
              ),
            },
            {
              path: 'moderation/reports/:id',
              element: (
                <RequireRole role="MODERATOR">
                  {placeholder(
                    'Report review',
                    'Report review arrives with the moderation feature. This page is a shell placeholder.',
                  )}
                </RequireRole>
              ),
            },
            {
              path: 'moderation/actions',
              element: (
                <RequireRole role="MODERATOR">
                  {placeholder(
                    'Moderation history',
                    'Moderation history arrives with the moderation feature. This page is a shell placeholder.',
                  )}
                </RequireRole>
              ),
            },
            {
              path: 'admin',
              element: (
                <RequireRole role="ADMIN">
                  <AdminOverviewPage />
                </RequireRole>
              ),
            },
            {
              path: 'admin/users',
              element: (
                <RequireRole role="ADMIN">
                  <UserListPage />
                </RequireRole>
              ),
            },
            {
              path: 'admin/categories',
              element: (
                <RequireRole role="ADMIN">
                  <CategoryListPage />
                </RequireRole>
              ),
            },
            {
              path: 'admin/banners',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Banners', 'Banner administration arrives with the marketing feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/banners/new',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('New banner', 'Banner editing arrives with the marketing feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/banners/:id/edit',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Edit banner', 'Banner editing arrives with the marketing feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/banners/:id/stats',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Banner statistics', 'Banner statistics arrive with the marketing feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/metrics',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Metrics', 'Business metrics arrive with the reporting feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/audit',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Audit log', 'The audit log arrives with the reporting feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'admin/privacy',
              element: (
                <RequireRole role="ADMIN">
                  {placeholder('Privacy requests', 'Privacy requests arrive with the privacy feature.')}
                </RequireRole>
              ),
            },
            {
              path: 'privacy',
              element: (
                <RequireAuth>
                  <PrivacyPage />
                </RequireAuth>
              ),
            },
            { path: 'help', element: <HelpPage /> },
            { path: 'terms', element: <TermsPage /> },
            { path: 'accessibility', element: <AccessibilityPage /> },
            { path: '*', element: <NotFoundPage /> },
          ],
        },
      ],
    },
  ];
}

export const appRoutes = createAppRoutes();
