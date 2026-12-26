import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminPage, adminSessions } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { AdminSessions } from './AdminSessions';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><AdminSessions /></MemoryRouter>);

test('lists sessions and never offers to revoke the one in use', async () => {
  renderIt();
  const own = await screen.findByRole('row', { name: /Maya Tran/ });
  expect(within(own).getByText('Chrome · macOS')).toBeInTheDocument();
  expect(within(own).getByText('This session')).toBeInTheDocument();
  expect(within(own).queryByRole('button')).not.toBeInTheDocument();
  const other = screen.getByRole('row', { name: /jon@pagoda.dev/ });
  expect(within(other).getByText('Not recorded')).toBeInTheDocument();
  expect(within(other).getByRole('button', { name: /Revoke/ })).toBeInTheDocument();
});

test('revoking asks first, then removes the session', async () => {
  const revoked: unknown[] = [];
  server.use(
    http.get('*/api/admin/sessions', () =>
      HttpResponse.json(adminPage(adminSessions.filter((s) => !revoked.includes(s.id))))),
    http.delete('*/api/admin/sessions/:id', ({ params }) => {
      revoked.push(params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: /Revoke jon@pagoda.dev/ }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
  expect(revoked).toEqual([]);

  await userEvent.click(screen.getByRole('button', { name: /Revoke jon@pagoda.dev/ }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Revoke session' }));
  await waitFor(() => expect(screen.queryByText('jon@pagoda.dev')).not.toBeInTheDocument());
  expect(revoked).toEqual(['session-2']);
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
});

test('a failed revoke keeps the dialog open and says why', async () => {
  server.use(http.delete('*/api/admin/sessions/:id', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: /Revoke jon@pagoda.dev/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Revoke session' }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/temporarily unavailable/);
  expect(screen.getByRole('button', { name: 'Revoke session' })).toBeEnabled();
});
