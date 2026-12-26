import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { createMemoryRouter, RouterProvider } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { server } from '@/test/msw/server';
import { NewApplication } from './NewApplication';

const sent: unknown[] = [];

beforeEach(() => {
  signInAsAdmin();
  sent.length = 0;
  server.events.on('request:start', async ({ request }) => {
    if (request.method === 'POST' && request.url.endsWith('/oauth/clients')) sent.push(await request.clone().json());
  });
});
afterEach(() => server.events.removeAllListeners());

function renderIt() {
  const router = createMemoryRouter(
    [{ path: '/admin/new-app', element: <NewApplication /> }, { path: '/admin/apps/:clientId', element: <p>Detail page</p> }],
    { initialEntries: ['/admin/new-app'] },
  );
  render(<RouterProvider router={router} />);
}

const submit = () => userEvent.click(screen.getByRole('button', { name: 'Register application' }));

test('registers a browser app, which has no secret', async () => {
  renderIt();
  await userEvent.type(screen.getByLabelText('Client ID'), 'acme-web');
  await userEvent.type(screen.getByLabelText('Name'), 'Acme');
  await userEvent.type(screen.getByLabelText('Redirect URIs'), 'https://acme.example/a{enter}{enter} http://localhost:3000/b ');
  await userEvent.click(screen.getByRole('checkbox', { name: /offline_access/ }));
  await submit();
  expect(await screen.findByText('Detail page')).toBeInTheDocument();
  expect(sent).toEqual([{
    clientId: 'acme-web', name: 'Acme', type: 'public', grantTypes: ['authorization_code', 'refresh_token'],
    redirectUris: ['https://acme.example/a', 'http://localhost:3000/b'], postLogoutRedirectUris: [],
    allowedScopes: ['openid', 'profile', 'email', 'offline_access'], audiences: ['authlyn-api'], firstParty: false,
  }]);
});

test('registers a service without user options and shows its secret once', async () => {
  renderIt();
  await userEvent.click(screen.getByRole('radio', { name: /Service without users/ }));
  expect(screen.queryByLabelText('Redirect URIs')).not.toBeInTheDocument();
  expect(screen.queryByRole('checkbox', { name: /openid/ })).not.toBeInTheDocument();
  await userEvent.type(screen.getByLabelText('Client ID'), 'billing-job');
  await userEvent.type(screen.getByLabelText('Name'), 'Billing');
  await userEvent.click(screen.getByRole('checkbox', { name: /orgs:read/ }));
  await submit();
  expect(await screen.findByText('secret-1')).toBeInTheDocument();
  expect(sent).toEqual([expect.objectContaining({
    type: 'confidential', grantTypes: ['client_credentials'], redirectUris: [], allowedScopes: ['orgs:read'],
  })]);
});

test('offers the admin scope only to our own applications, and drops it when that changes', async () => {
  renderIt();
  const admin = () => screen.queryByRole('checkbox', { name: /platform admins/ });
  expect(admin()).not.toBeInTheDocument();
  const own = screen.getByRole('checkbox', { name: /our own application/ });
  await userEvent.click(own);
  await userEvent.click(admin()!);
  await userEvent.click(own);
  await userEvent.type(screen.getByLabelText('Client ID'), 'acme-web');
  await userEvent.type(screen.getByLabelText('Name'), 'Acme');
  await userEvent.type(screen.getByLabelText('Redirect URIs'), 'https://acme.example/');
  await submit();
  expect(await screen.findByText('Detail page')).toBeInTheDocument();
  expect(sent).toEqual([expect.objectContaining({ allowedScopes: ['openid', 'profile', 'email'], firstParty: false })]);
});

test.each([
  'http://acme.example/', '/callback', 'javascript:alert(1)', 'https://acme.example/#x', 'https://acme.example/*',
  'https://acme.example@evil.example/', 'http://localhost.evil.example/', 'https:acme.example',
])('refuses the redirect URI %s without sending it', async (uri) => {
  renderIt();
  await userEvent.type(screen.getByLabelText('Client ID'), 'acme-web');
  await userEvent.type(screen.getByLabelText('Name'), 'Acme');
  await userEvent.type(screen.getByLabelText('Redirect URIs'), uri);
  await submit();
  expect(await screen.findByText(/^Not allowed:/)).toBeInTheDocument();
  expect(sent).toEqual([]);
});

test('says when the client ID is taken', async () => {
  server.use(http.post('*/api/admin/oauth/clients', () => new HttpResponse(null, { status: 409 })));
  renderIt();
  await userEvent.type(screen.getByLabelText('Client ID'), 'acme-web');
  await userEvent.type(screen.getByLabelText('Name'), 'Acme');
  await userEvent.type(screen.getByLabelText('Redirect URIs'), 'https://acme.example/');
  await submit();
  expect(await screen.findByText('That client ID is taken')).toBeInTheDocument();
  expect(screen.getByLabelText('Client ID')).toHaveFocus();
});
