import { render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { server } from '@/test/msw/server';
import { Applications } from './Applications';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Applications /></MemoryRouter>);

test('lists registered applications with their kind and status', async () => {
  renderIt();
  const acme = await screen.findByRole('row', { name: /Acme/ });
  expect(within(acme).getByRole('link', { name: 'Acme' })).toHaveAttribute('href', '/admin/apps/acme-web');
  expect(within(acme).getByText('Browser or mobile app')).toBeInTheDocument();
  expect(within(acme).getByText('https://acme.example/callback')).toBeInTheDocument();
  expect(within(acme).getByText('Enabled')).toBeInTheDocument();
  const job = screen.getByRole('row', { name: /Billing job/ });
  expect(within(job).getByText('Service without users')).toBeInTheDocument();
  expect(within(job).getByText('Disabled')).toBeInTheDocument();
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
});

test('says when nothing is registered', async () => {
  server.use(http.get('*/api/admin/oauth/clients', () => HttpResponse.json([])));
  renderIt();
  expect(await screen.findByText('No applications yet')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'New application' })).toBeInTheDocument();
});

test('says when the list cannot be loaded', async () => {
  server.use(http.get('*/api/admin/oauth/clients', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load the applications");
});
