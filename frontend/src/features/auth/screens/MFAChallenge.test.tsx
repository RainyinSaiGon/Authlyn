import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { server } from '@/test/msw/server';
import { MFAChallenge } from './MFAChallenge';

const renderChallenge = (state: object | null = { mfaToken: 'mfa-1' }) => render(
  <MemoryRouter initialEntries={[{ pathname: '/auth/mfa', state }]}><MFAChallenge /></MemoryRouter>,
);

const answerWith = (status: number) =>
  server.use(http.post('*/api/public/auth/mfa/challenge', () => new HttpResponse(null, { status })));

async function verify(label: string, code: string) {
  await userEvent.type(screen.getByLabelText(label), code);
  await userEvent.click(screen.getByRole('button', { name: 'Verify' }));
}

// The happy paths are in SignIn.test.tsx, where the token comes from.
describe('MFAChallenge', () => {
  it('shows a wrong code on the field and lets the user try again', async () => {
    answerWith(403);
    renderChallenge();
    await verify('Code from your authenticator app', '000000');
    const field = screen.getByLabelText('Code from your authenticator app');
    expect(await screen.findByText(/That code is wrong/)).toBeInTheDocument();
    expect(field).toHaveFocus();
    expect(field).toHaveAttribute('aria-invalid', 'true');
  });

  it('takes a recovery code instead', async () => {
    let body: unknown;
    server.use(http.post('*/api/public/auth/mfa/challenge', async ({ request }) => {
      body = await request.json();
      return new HttpResponse(null, { status: 403 });
    }));
    renderChallenge();
    await userEvent.click(screen.getByRole('button', { name: 'Use a recovery code' }));
    expect(screen.getByRole('heading', { level: 1, name: 'Use a recovery code' })).toBeInTheDocument();
    await verify('Recovery code', 'aaaa-bbbb-cccc-dddd');
    expect(await screen.findByText('That code is wrong or was used before')).toBeInTheDocument();
    expect(body).toEqual({ mfaToken: 'mfa-1', code: 'aaaa-bbbb-cccc-dddd' });
  });

  it('explains the limit on attempts', async () => {
    answerWith(429);
    renderChallenge();
    await verify('Code from your authenticator app', '000000');
    expect(await screen.findByRole('alert')).toHaveTextContent(/too many attempts/i);
  });

  it('sends the user back to sign in when the first step is too old', async () => {
    answerWith(401);
    renderChallenge();
    await verify('Code from your authenticator app', '123456');
    expect(await screen.findByRole('heading', { name: 'Sign in again' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to sign in' })).toHaveAttribute('href', '/auth/sign-in');
  });

  it('has nothing to check without a first step', () => {
    renderChallenge(null);
    expect(screen.getByRole('link', { name: 'Back to sign in' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Verify' })).not.toBeInTheDocument();
  });
});
