import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { oauthClients } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { ApplicationDetail } from './ApplicationDetail';

beforeEach(signInAsAdmin);

function renderIt(clientId = 'acme-web') {
  const router = createMemoryRouter(
    [{ path: '/admin/apps/:clientId', element: <ApplicationDetail /> }, { path: '/admin/apps', element: <p>All applications</p> }],
    { initialEntries: [`/admin/apps/${clientId}`] },
  );
  render(<RouterProvider router={router} />);
}

/** Records what is sent, and answers with the change applied from then on. */
function recordChanges() {
  const sent: object[] = [];
  let client: object = oauthClients[0]!;
  server.use(
    http.get('*/api/admin/oauth/clients/:id', () => HttpResponse.json(client)),
    http.patch('*/api/admin/oauth/clients/:id', async ({ request }) => {
      const change = await request.json() as object;
      sent.push(change);
      client = { ...client, ...change };
      return HttpResponse.json(client);
    }),
  );
  return sent;
}

test('saves edited details', async () => {
  const sent = recordChanges();
  renderIt();
  const name = await screen.findByLabelText('Name');
  await userEvent.clear(name);
  await userEvent.type(name, 'Acme 2');
  await userEvent.click(screen.getByRole('checkbox', { name: /orgs:read/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Save changes' }));
  expect(await screen.findByText('Saved.')).toBeInTheDocument();
  expect(await screen.findByRole('heading', { level: 1, name: 'Acme 2' })).toBeInTheDocument();
  expect(sent).toEqual([{
    name: 'Acme 2', allowedScopes: ['email', 'openid', 'orgs:read'],
    redirectUris: ['https://acme.example/callback'], postLogoutRedirectUris: [],
  }]);
});

test('asks before disabling', async () => {
  const sent = recordChanges();
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Disable…' }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
  expect(sent).toEqual([]);
  await userEvent.click(screen.getByRole('button', { name: 'Disable…' }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Disable' }));
  expect(await screen.findByText('Disabled')).toBeInTheDocument();
  expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  expect(sent).toEqual([{ enabled: false }]);
});

test('offers a new secret only to applications that have one', async () => {
  renderIt();
  await screen.findByRole('button', { name: 'Delete…' });
  expect(screen.queryByRole('button', { name: 'New secret…' })).not.toBeInTheDocument();
});

test('shows a new secret', async () => {
  renderIt('billing-job');
  await userEvent.click(await screen.findByRole('button', { name: 'New secret…' }));
  await userEvent.click(screen.getByRole('button', { name: 'Make new secret' }));
  expect(await screen.findByText('secret-2')).toBeInTheDocument();
});

test('returns to the list after deleting', async () => {
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Delete…' }));
  await userEvent.click(screen.getByRole('button', { name: 'Delete application' }));
  expect(await screen.findByText('All applications')).toBeInTheDocument();
});

test('a failed delete keeps the dialog open and says why', async () => {
  server.use(http.delete('*/api/admin/oauth/clients/:id', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Delete…' }));
  await userEvent.click(screen.getByRole('button', { name: 'Delete application' }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/temporarily unavailable/);
});

test('says when the application does not exist', async () => {
  renderIt('nope');
  expect(await screen.findByText('Application not found')).toBeInTheDocument();
});
