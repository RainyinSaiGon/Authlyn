import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminApiKeys, adminPage } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { DevApiKeys } from './DevApiKeys';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><DevApiKeys /></MemoryRouter>);

test("lists everyone's keys with their owner", async () => {
  renderIt();
  expect(await screen.findByRole('row', { name: /Maya Tran.*Backup script.*ak_1a2b3c4d/ })).toBeInTheDocument();
  expect(screen.getByRole('row', { name: /jon@pagoda.dev.*Old script.*Expired/ })).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Maya Tran' })).toHaveAttribute('href', '/admin/users/user-1');
  expect(screen.getByRole('status')).toHaveTextContent('2 API keys');
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
});

test('revokes a key after asking', async () => {
  const revoked: unknown[] = [];
  server.use(
    http.get('*/api/admin/api-keys', () => HttpResponse.json(adminPage(adminApiKeys.filter((k) => !revoked.includes(k.id))))),
    http.delete('*/api/admin/api-keys/:id', ({ params }) => {
      revoked.push(params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Revoke Backup script of Maya Tran' }));
  expect(revoked).toEqual([]);
  await userEvent.click(screen.getByRole('button', { name: 'Revoke key' }));
  expect(await screen.findByText('1 API key')).toBeInTheDocument();
  expect(revoked).toEqual(['key-1']);
  expect(screen.queryByText('Backup script')).not.toBeInTheDocument();
});

test('a failed revoke keeps the dialog open and says why', async () => {
  server.use(http.delete('*/api/admin/api-keys/:id', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Revoke Backup script of Maya Tran' }));
  await userEvent.click(screen.getByRole('button', { name: 'Revoke key' }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/temporarily unavailable/);
});
