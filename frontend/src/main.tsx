import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { RouterProvider } from 'react-router-dom';
import '@fontsource/inter/400.css';
import '@fontsource/inter/500.css';
import '@fontsource/inter/600.css';
import '@fontsource/inter/700.css';
import './index.css';
import { createAppRouter } from './app/router';
import { ErrorBoundary } from './components/feedback/ErrorBoundary';

const container = document.getElementById('root');
if (!container) {
  throw new Error('Root container is missing');
}

createRoot(container).render(
  <StrictMode>
    <ErrorBoundary>
      <RouterProvider router={createAppRouter()} />
    </ErrorBoundary>
  </StrictMode>,
);
