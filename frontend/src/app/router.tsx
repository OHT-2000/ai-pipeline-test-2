import { createBrowserRouter } from 'react-router-dom';
import { createAppRoutes } from './routes';

export function createAppRouter() {
  return createBrowserRouter(createAppRoutes());
}
