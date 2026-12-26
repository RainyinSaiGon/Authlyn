import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { server } from '@/test/msw/server';
import { Roles } from './Roles';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Roles /></MemoryRouter>);

test('lists roles with their organization', async () => {
  renderIt();
  const role = await screen.findByRole('row', { name: /Billing Administrator/ });
  expect(within(role).getByText('billing-admin')).toBeInTheDocument();
  expect(within(role).getByText('Pagoda')).toBeInTheDocument();
  expect(within(role).getByText('3 members')).toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent('1 role');
});

test('a failed load can be tried again', async () => {
  server.use(http.get('*/api/admin/roles', () => new HttpResponse(null, { status: 500 }), { once: true }));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load the roles.");
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('Billing Administrator')).toBeInTheDocument();
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});
