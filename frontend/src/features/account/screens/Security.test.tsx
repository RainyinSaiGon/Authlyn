import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { securityEvents, testUser } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Security } from './Security';

beforeEach(() => {
  localStorage.setItem('authlyn.token', 'test-token');
});

afterEach(() => {
  localStorage.clear();
});

const renderSecurity = () => render(<MemoryRouter><Security /></MemoryRouter>);

async function fill(current: string, next: string, confirm = next) {
  await userEvent.type(await screen.findByLabelText('Current password'), current);
  await userEvent.type(screen.getByLabelText('New password'), next);
  await userEvent.type(screen.getByLabelText('Confirm new password'), confirm);
  await userEvent.click(screen.getByRole('button', { name: 'Change password' }));
}

test('lists recent events, with the browser for sign-ins', async () => {
  renderSecurity();
  const [, changed, signIn] = within(await screen.findByRole('table')).getAllByRole('row');
  expect(changed).toHaveTextContent('Password changed');
  expect(signIn).toHaveTextContent('Signed inChrome · macOS');
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
});

test('changes the password, clears the form and reloads the events', async () => {
  const sent: unknown[] = [];
  server.use(
    http.post('*/api/auth/password', async ({ request }) => {
      sent.push(await request.json());
      return new HttpResponse(null, { status: 204 });
    }),
    http.get('*/api/auth/security-events', () => HttpResponse.json(sent.length ? securityEvents : securityEvents.slice(1))),
  );
  renderSecurity();
  await fill('Old-pass-1', 'N3w-password!');

  expect(await screen.findByText(/Password changed\. Your other sessions/)).toBeInTheDocument();
  expect(sent).toEqual([{ currentPassword: 'Old-pass-1', newPassword: 'N3w-password!' }]);
  expect(screen.getByLabelText('Current password')).toHaveValue('');
  expect(await screen.findByRole('cell', { name: 'Password changed' })).toBeInTheDocument();
});

test('a wrong current password is shown on its field', async () => {
  server.use(http.post('*/api/auth/password', () => new HttpResponse(null, { status: 403 })));
  renderSecurity();
  await fill('Wrong-pass-1', 'N3w-password!');
  expect(await screen.findByText('That is not your current password')).toBeInTheDocument();
  expect(screen.getByLabelText('Current password')).toHaveFocus();
});

test('refuses the same password and a mismatch without calling the API', async () => {
  const calls: string[] = [];
  server.use(http.post('*/api/auth/password', () => {
    calls.push('password');
    return new HttpResponse(null, { status: 204 });
  }));
  renderSecurity();
  await fill('Old-pass-1', 'Old-pass-1', 'other');
  expect(await screen.findByText('Choose a password different from the current one')).toBeInTheDocument();
  expect(screen.getByText('Passwords do not match')).toBeInTheDocument();
  expect(calls).toEqual([]);
});

test('says so when there have been too many attempts', async () => {
  server.use(http.post('*/api/auth/password', () => new HttpResponse(null, { status: 429 })));
  renderSecurity();
  await fill('Old-pass-1', 'N3w-password!');
  expect(await screen.findByRole('alert')).toHaveTextContent(/Too many attempts/);
});

test('an account without a password gets an explanation instead of the form', async () => {
  server.use(http.get('*/api/me', () => HttpResponse.json({ ...testUser, hasPassword: false })));
  renderSecurity();
  expect(await screen.findByText(/Your account has no password/)).toBeInTheDocument();
  expect(screen.queryByLabelText('Current password')).not.toBeInTheDocument();
});

test('offers to try again when the events cannot be loaded', async () => {
  server.use(http.get('*/api/auth/security-events', () => new HttpResponse(null, { status: 500 }), { once: true }));
  renderSecurity();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load your security events.");
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByRole('table')).toBeInTheDocument();
});
