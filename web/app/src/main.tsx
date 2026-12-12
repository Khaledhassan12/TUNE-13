import { QueryClientProvider } from '@tanstack/react-query';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter, RouterProvider } from 'react-router';
import { queryClient } from '@/lib/queryClient';
import { routes } from '@/routes';
import '@/styles/global.css';

// The site is served from the root in development and from a subpath when it is
// published under one (a static host, base set at build time). Vite's BASE_URL is
// "/" in the first case, so the router's basename is empty and nothing changes.
const basename = import.meta.env.BASE_URL.replace(/\/$/, '');
const router = createBrowserRouter(routes, { basename });

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  </StrictMode>,
);
