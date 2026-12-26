import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { Profile } from './Profile';
import { testUser } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';

beforeEach(() => {
  localStorage.setItem('authlyn.token', 'test-token');
});

afterEach(() => {
  localStorage.clear();
});

function renderProfile() {
  return render(
    <MemoryRouter initialEntries={['/account/profile']}>
      <Routes>
        <Route path="/account/profile" element={<Profile />} />
        <Route path="/auth/sign-in" element={<p>Sign in page</p>} />
      </Routes>
    </MemoryRouter>
  );
}

describe('Profile', () => {
  it('shows the signed-in user from /api/me', async () => {
    renderProfile();
    expect(screen.getByRole('heading', { level: 1, name: /loading your profile/i })).toBeInTheDocument();
    expect(await screen.findByRole('heading', { level: 1, name: /maya tran/i })).toBeInTheDocument();
    expect(screen.getByText(/maya\.tran@pagoda\.dev — since 12 Mar 2024/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Confirm your email' })).not.toBeInTheDocument();
  });

  it('links to email confirmation only while the email is unverified', async () => {
    server.use(http.get('*/api/me', () => HttpResponse.json({ ...testUser, emailVerified: false })));
    renderProfile();
    expect(await screen.findByRole('link', { name: 'Confirm your email' })).toHaveAttribute('href', '/auth/verify-email');
  });

  it('shows an error when the profile cannot be loaded', async () => {
    server.use(http.get('*/api/me', () => new HttpResponse(null, { status: 500 })));
    renderProfile();
    expect(await screen.findByRole('alert')).toHaveTextContent(/couldn't load your profile/i);
  });

  it('signs out: calls the API, clears the session and goes to sign in', async () => {
    let logoutAuth: string | null = null;
    server.use(
      http.post('*/api/auth/logout', ({ request }) => {
        logoutAuth = request.headers.get('Authorization');
        return new HttpResponse(null, { status: 204 });
      })
    );
    const user = userEvent.setup();
    renderProfile();

    await user.click(screen.getByRole('button', { name: /sign out/i }));

    expect(await screen.findByText('Sign in page')).toBeInTheDocument();
    expect(logoutAuth).toBe('Bearer test-token');
    expect(localStorage.getItem('authlyn.token')).toBeNull();
  });

  it('renders the PROFILE eyebrow', () => {
    renderProfile();
    expect(screen.getByText('PROFILE')).toBeInTheDocument();
  });

  it('saves a new display name and shows it in the heading', async () => {
    const sent: unknown[] = [];
    server.use(http.patch('*/api/me/profile', async ({ request }) => {
      sent.push(await request.json());
      return HttpResponse.json({ ...testUser, displayName: 'Maya T.' });
    }));
    const user = userEvent.setup();
    renderProfile();
    const name = await screen.findByLabelText('Display name');
    expect(name).toHaveValue('Maya Tran');
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();

    await user.clear(name);
    await user.type(name, ' Maya T. ');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Maya T.' })).toBeInTheDocument();
    expect(screen.getByText('Saved')).toBeInTheDocument();
    expect(sent).toEqual([{ displayName: 'Maya T.' }]);
    expect(name).toHaveValue('Maya T.');
  });

  it('refuses a name that is too long without calling the API', async () => {
    const user = userEvent.setup();
    renderProfile();
    const name = await screen.findByLabelText('Display name');
    await user.clear(name);
    await user.click(name);
    await user.paste('x'.repeat(121));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Use 120 characters or fewer')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Maya Tran' })).toBeInTheDocument();
  });

  it('keeps what was typed when saving fails', async () => {
    server.use(http.patch('*/api/me/profile', () => new HttpResponse(null, { status: 503 })));
    const user = userEvent.setup();
    renderProfile();
    const name = await screen.findByLabelText('Display name');
    await user.type(name, '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/temporarily unavailable/);
    expect(name).toHaveValue('Maya Tran!');
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });

  it('shows which ways to sign in are set up', async () => {
    renderProfile();
    const items = within(await screen.findByRole('list', { name: 'Ways to sign in' })).getAllByRole('listitem');
    expect(items.map((item) => item.textContent)).toEqual([
      'PasswordOn', 'GoogleNot set up', 'GitHubmaya@github.exampleOn',
    ]);
  });
});
