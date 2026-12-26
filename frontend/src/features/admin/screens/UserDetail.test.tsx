import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminUserDetail } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { UserDetail } from './UserDetail';

beforeEach(signInAsAdmin);

const renderIt = () => render(
  <MemoryRouter initialEntries={['/admin/users/user-2']}>
    <Routes><Route path="/admin/users/:id" element={<UserDetail />} /></Routes>
  </MemoryRouter>,
);

test('shows the user named in the URL', async () => {
  server.use(http.get('*/api/admin/users/:id', ({ params }) =>
    HttpResponse.json({ ...adminUserDetail, id: params.id, displayName: 'Jon Park' })));
  renderIt();
  expect(await screen.findByRole('heading', { level: 1, name: 'Jon Park' })).toBeInTheDocument();
  expect(screen.getByText('user-2')).toBeInTheDocument();
  expect(screen.getByText('password, google')).toBeInTheDocument();
  expect(screen.getByText('Not in any organization.')).toBeInTheDocument();
});

test('a session can be revoked from the Sessions tab', async () => {
  let revoked = false;
  server.use(
    http.get('*/api/admin/users/:id', () =>
      HttpResponse.json(revoked ? { ...adminUserDetail, sessions: [] } : adminUserDetail)),
    http.delete('*/api/admin/sessions/session-2', () => {
      revoked = true;
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderIt();
  await userEvent.click(await screen.findByRole('tab', { name: 'Sessions' }));
  await userEvent.click(screen.getByRole('button', { name: /^Revoke/ }));
  await userEvent.click(screen.getByRole('button', { name: 'Revoke session' }));
  expect(await screen.findByText('No active sessions')).toBeInTheDocument();
});

test('two-step sign-in can be turned off for a user who lost their phone', async () => {
  const turnedOff: unknown[] = [];
  server.use(
    http.get('*/api/admin/users/:id', () => HttpResponse.json({ ...adminUserDetail, twoStepSignIn: !turnedOff.length })),
    http.delete('*/api/admin/users/:id/mfa', ({ params }) => {
      turnedOff.push(params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Turn off two-step sign-in' }));
  await userEvent.click(screen.getByRole('button', { name: 'Turn off' }));
  await waitFor(() => expect(screen.queryByRole('button', { name: 'Turn off two-step sign-in' })).not.toBeInTheDocument());
  expect(turnedOff).toEqual([adminUserDetail.id]);
});

test('an admin is not offered it for their own account', async () => {
  localStorage.setItem('authlyn.userId', adminUserDetail.id);
  server.use(http.get('*/api/admin/users/:id', () => HttpResponse.json({ ...adminUserDetail, twoStepSignIn: true })));
  renderIt();
  expect(await screen.findByText('TWO-STEP SIGN-IN')).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Turn off two-step sign-in' })).not.toBeInTheDocument();
});

test.each([404, 400])('a %s answer means the user was not found', async (status) => {
  server.use(http.get('*/api/admin/users/:id', () => new HttpResponse(null, { status })));
  renderIt();
  expect(await screen.findByText('User not found')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Back to users' })).toBeInTheDocument();
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});
