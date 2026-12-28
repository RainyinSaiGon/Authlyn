import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { SignUp, AFTER_SIGN_UP_PATH } from './SignUp';
import { server } from '@/test/msw/server';
import { ACCESS_TOKEN_KEY } from '@/features/auth/session';

const resume = vi.hoisted(() => vi.fn());
vi.mock('@/features/auth/oauthFlow', async (original) => ({
  ...(await original<typeof import('@/features/auth/oauthFlow')>()),
  resumeOAuthRequest: resume,
}));

function renderSignUp(url = '/auth/sign-up') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/auth/sign-up" element={<SignUp />} />
        <Route path={AFTER_SIGN_UP_PATH} element={<p>Verify email page</p>} />
      </Routes>
    </MemoryRouter>
  );
}

const passwordInput = () => screen.getByLabelText(/^password$/i);

describe('SignUp', () => {
  it('renders the form and links', () => {
    renderSignUp();
    expect(screen.getByRole('heading', { level: 1, name: /sign up/i })).toBeInTheDocument();
    expect(screen.getByLabelText(/display name/i)).toHaveAttribute('autocomplete', 'name');
    expect(screen.getByLabelText(/email/i)).toHaveAttribute('autocomplete', 'email');
    expect(passwordInput()).toHaveAttribute('autocomplete', 'new-password');
    expect(screen.getByRole('button', { name: /create account/i })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /sign up with a passkey/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /terms/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /privacy/i })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /sign in/i })).toBeInTheDocument();
  });

  it('goes on to the application the user came from', async () => {
    const user = userEvent.setup();
    renderSignUp('/auth/sign-up?flow=oauth&request=client_id%3Dacme-web');
    await user.type(screen.getByLabelText(/email/i), 'new@pagoda.dev');
    await user.type(passwordInput(), 'Correct-horse-1');
    await user.click(screen.getByRole('button', { name: /create account/i }));
    await waitFor(() => expect(resume).toHaveBeenCalledWith('client_id=acme-web'));
  });

  it('ticks off password rules as the user types', async () => {
    const user = userEvent.setup();
    renderSignUp();
    const rules = screen.getByRole('list', { name: 'Requirements' });

    expect(within(rules).getByText(/an uppercase letter/i)).toHaveTextContent('(not met)');

    await user.type(passwordInput(), 'Ab1!');

    expect(within(rules).getByText(/an uppercase letter/i)).toHaveTextContent('(met)');
    expect(within(rules).getByText(/a symbol/i)).toHaveTextContent('(met)');
    expect(within(rules).getByText(/8 to 128 characters/i)).toHaveTextContent('(not met)');
  });

  it('creates the account, stores the session and goes to the verify email page', async () => {
    let body: unknown;
    server.use(
      http.post('*/api/public/auth/signup', async ({ request }) => {
        body = await request.json();
        return HttpResponse.json(
          { userId: 'u', sessionId: 's', accessToken: 'new-access', refreshToken: 'new-refresh', createdAt: '2026-11-14T00:00:00Z' },
          { status: 201 }
        );
      })
    );
    const user = userEvent.setup();
    renderSignUp();

    await user.type(screen.getByLabelText(/email/i), 'new@pagoda.dev');
    await user.type(passwordInput(), 'Str0ng-pass');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(await screen.findByText('Verify email page')).toBeInTheDocument();
    // A blank display name is left out rather than sent as "".
    expect(body).toEqual({ email: 'new@pagoda.dev', password: 'Str0ng-pass' });
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBe('new-access');
  });

  it('rejects a weak password without calling the API', async () => {
    let called = false;
    server.use(http.post('*/api/public/auth/signup', () => { called = true; return HttpResponse.json({}); }));
    const user = userEvent.setup();
    renderSignUp();

    await user.type(screen.getByLabelText(/email/i), 'new@pagoda.dev');
    await user.type(passwordInput(), 'password');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(await screen.findByText('Password does not meet all the requirements')).toBeInTheDocument();
    expect(called).toBe(false);
  });

  it('marks the email field when the account already exists', async () => {
    server.use(http.post('*/api/public/auth/signup', () => new HttpResponse(null, { status: 409 })));
    const user = userEvent.setup();
    renderSignUp();

    await user.type(screen.getByLabelText(/email/i), 'taken@pagoda.dev');
    await user.type(passwordInput(), 'Str0ng-pass');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(await screen.findByText(/an account with this email already exists/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/email/i)).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText(/email/i)).toHaveFocus();
  });
});
