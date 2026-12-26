import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminAuditEvents, adminPage } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { AuditLog } from './AuditLog';

beforeEach(signInAsAdmin);

const renderIt = (path = '/admin/audit') =>
  render(<MemoryRouter initialEntries={[path]}><AuditLog /></MemoryRouter>);

test('lists audit events with who did what to whom', async () => {
  renderIt();
  const assigned = await screen.findByRole('row', { name: /role\.assigned/ });
  expect(within(assigned).getByText('role: billing-admin')).toBeInTheDocument();
  expect(within(assigned).getByRole('link', { name: 'Maya Tran' })).toHaveAttribute('href', '/admin/users/user-1');
  expect(within(assigned).getByRole('link', { name: 'jon@pagoda.dev' })).toHaveAttribute('href', '/admin/users/user-2');
  expect(within(assigned).getByText('Pagoda')).toBeInTheDocument();
  expect(within(screen.getByRole('row', { name: /platform_admin_granted/ })).getByText('System')).toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent('2 events');
});

test('event type, search and page are sent to the API, and Clear filters resets them', async () => {
  const searches: string[] = [];
  server.use(http.get('*/api/admin/audit-log', ({ request }) => {
    const { search, searchParams } = new URL(request.url);
    searches.push(search);
    return HttpResponse.json(adminPage(searchParams.has('q') ? [] : adminAuditEvents, { totalPages: 3 }));
  }));
  renderIt('/admin/audit?page=1');
  await screen.findByText('page 2 / 3');
  expect(searches).toEqual(['?page=1&size=20']);

  await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Event type' }), 'role.assigned');
  await waitFor(() => expect(searches.at(-1)).toBe('?page=0&size=20&event=role.assigned'));
  await userEvent.type(screen.getByRole('searchbox', { name: 'Search by user' }), 'nobody{Enter}');
  await waitFor(() => expect(searches.at(-1)).toBe('?page=0&size=20&q=nobody&event=role.assigned'));

  await userEvent.click(await screen.findByRole('button', { name: 'Clear filters' }));
  await waitFor(() => expect(searches.at(-1)).toBe('?page=0&size=20'));
});
