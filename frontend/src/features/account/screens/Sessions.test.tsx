import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { accountSessions } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Sessions } from './Sessions';

beforeEach(() => {
  localStorage.setItem('authlyn.token', 'test-token');
});

afterEach(() => {
  localStorage.clear();
});

const renderSessions = () => render(
  <MemoryRouter initialEntries={['/account/sessions']}>
    <Routes>
      <Route path="/account/sessions" element={<Sessions />} />
      <Route path="/auth/sign-in" element={<p>Sign in page</p>} />
    </Routes>
  </MemoryRouter>
);

test('lists the sessions and marks the current one', async () => {
  renderSessions();
  const [current, other] = within(await screen.findByRole('list', { name: 'Active sessions' })).getAllByRole('listitem');
  expect(screen.getByRole('heading', { level: 1, name: '2 active sessions' })).toBeInTheDocument();
  expect(current).toHaveTextContent('Chrome · macOS');
  expect(current).toHaveTextContent('This device');
  expect(other).toHaveTextContent('Unknown device');
  expect(other).not.toHaveTextContent('This device');
});

test('signing out one session asks first, then removes it', async () => {
  const revoked: unknown[] = [];
  server.use(
    http.get('*/api/auth/sessions', () => HttpResponse.json(accountSessions.filter((s) => !revoked.includes(s.id)))),
    http.delete('*/api/auth/sessions/:id', ({ params }) => {
      revoked.push(params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderSessions();
  await userEvent.click(await screen.findByRole('button', { name: /Sign out Unknown device/ }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
  expect(revoked).toEqual([]);

  await userEvent.click(screen.getByRole('button', { name: /Sign out Unknown device/ }));
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Sign out' }));
  expect(await screen.findByRole('heading', { level: 1, name: '1 active session' })).toBeInTheDocument();
  expect(revoked).toEqual(['session-2']);
  expect(screen.queryByRole('button', { name: 'Sign out all others' })).not.toBeInTheDocument();
});

test('signs out all others after asking, and says when it fails', async () => {
  let calls = 0;
  server.use(http.post('*/api/auth/logout-others', () => new HttpResponse(null, { status: ++calls === 1 ? 503 : 204 })));
  renderSessions();
  await userEvent.click(await screen.findByRole('button', { name: 'Sign out all others' }));
  const confirm = within(screen.getByRole('dialog')).getByRole('button', { name: 'Sign out others' });
  await userEvent.click(confirm);
  expect(await screen.findByRole('alert')).toHaveTextContent(/temporarily unavailable/);

  await userEvent.click(confirm);
  await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  expect(calls).toBe(2);
});

test('signing out of this device goes to the sign-in page', async () => {
  renderSessions();
  await userEvent.click(await screen.findByRole('button', { name: 'Sign out of this device' }));
  expect(await screen.findByText('Sign in page')).toBeInTheDocument();
  expect(localStorage.getItem('authlyn.token')).toBeNull();
});

test('offers to try again when the sessions cannot be loaded', async () => {
  server.use(http.get('*/api/auth/sessions', () => new HttpResponse(null, { status: 500 }), { once: true }));
  renderSessions();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load your sessions.");
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByRole('list', { name: 'Active sessions' })).toBeInTheDocument();
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});
