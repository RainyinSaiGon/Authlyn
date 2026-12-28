import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { apiKeys } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { ApiKeys } from './ApiKeys';

beforeEach(() => localStorage.setItem('authlyn.token', 'test-token'));
afterEach(() => localStorage.clear());

const renderIt = () => render(<MemoryRouter><ApiKeys /></MemoryRouter>);
const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));

test('lists keys, and says which one expired', async () => {
  renderIt();
  const [, backup, old] = within(await screen.findByRole('table')).getAllByRole('row');
  expect(backup).toHaveTextContent(/Backup script.*ak_1a2b3c4d….*orgs:read.*Never/);
  expect(old).toHaveTextContent(/Old script.*orgs:read, orgs:write.*Expired/);
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
});

test('makes a key and shows it once', async () => {
  const sent: unknown[] = [];
  server.use(
    http.get('*/api/me/api-keys', () => HttpResponse.json(sent.length ? apiKeys.slice(0, 1) : [])),
    http.post('*/api/me/api-keys', async ({ request }) => {
      sent.push(await request.json());
      return HttpResponse.json({ apiKey: apiKeys[0], key: 'ak_secret' }, { status: 201 });
    }),
  );
  renderIt();
  expect(await screen.findByText(/No keys yet/)).toBeInTheDocument();
  await click('New API key');
  await userEvent.type(screen.getByLabelText('Name'), 'Backup script');
  await userEvent.click(screen.getByRole('checkbox', { name: /Change your organizations/ }));
  await userEvent.selectOptions(screen.getByLabelText('Expires'), 'Never');
  await click('Make key');

  await screen.findByRole('button', { name: 'Show key' });
  expect(screen.queryByText('ak_secret')).not.toBeInTheDocument();
  await click('Show key');
  expect(screen.getByText('ak_secret')).toBeInTheDocument();
  await click('Hide key');
  expect(screen.queryByText('ak_secret')).not.toBeInTheDocument();
  await click('Show key');
  expect(sent).toEqual([{ name: 'Backup script', scopes: ['orgs:read', 'orgs:write'], expiresInDays: null }]);
  expect(await screen.findByRole('table')).toHaveTextContent('Backup script');
  await click("I've copied it");
  expect(screen.queryByText('ak_secret')).not.toBeInTheDocument();
});

test('asks for a name and at least one permission', async () => {
  renderIt();
  await click('New API key');
  await userEvent.click(screen.getByRole('checkbox', { name: /See your organizations/ }));
  await click('Make key');
  expect(await screen.findByText('Enter a name')).toBeInTheDocument();
  expect(screen.getByText('Choose at least one')).toBeInTheDocument();
});

test('explains the limit on keys', async () => {
  server.use(http.post('*/api/me/api-keys', () => new HttpResponse(null, { status: 409 })));
  renderIt();
  await click('New API key');
  await userEvent.type(screen.getByLabelText('Name'), 'One more');
  await click('Make key');
  expect(await screen.findByRole('alert')).toHaveTextContent(/Revoke one first/);
});

test.each([204, 404])('revokes a key (%s)', async (status) => {
  let revoked = false;
  server.use(
    http.get('*/api/me/api-keys', () => HttpResponse.json(revoked ? [] : apiKeys.slice(0, 1))),
    http.delete('*/api/me/api-keys/key-1', () => {
      revoked = true;
      return new HttpResponse(null, { status });
    }),
  );
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Revoke Backup script' }));
  await click('Revoke key');
  expect(await screen.findByText(/No keys yet/)).toBeInTheDocument();
});

test('a failed load can be retried', async () => {
  server.use(http.get('*/api/me/api-keys', () => new HttpResponse(null, { status: 500 }), { once: true }));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Try again' }));
  expect(await screen.findByRole('table')).toBeInTheDocument();
});
