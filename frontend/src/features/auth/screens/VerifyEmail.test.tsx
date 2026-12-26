import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { ACCESS_TOKEN_KEY } from '@/features/auth/session';
import { testUser } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { SignIn } from './SignIn';
import { VerifyEmail } from './VerifyEmail';

function ShowSearch() {
  return <p data-testid="search">{useLocation().search}</p>;
}

function renderIt(url = '/auth/verify-email') {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/auth/verify-email" element={<><VerifyEmail /><ShowSearch /></>} />
        <Route path="/auth/sign-in" element={<SignIn />} />
      </Routes>
    </MemoryRouter>,
  );
}

const signedIn = () => localStorage.setItem(ACCESS_TOKEN_KEY, 'test-token');
const verifyAnswers = (status: number) =>
  server.use(http.post('*/api/auth/verify-email', () => new HttpResponse(null, { status })));

beforeEach(() => {
  localStorage.clear();
  server.use(http.get('*/api/me', () => HttpResponse.json({ ...testUser, emailVerified: false })));
});

test('after sign-up it shows where the link went and can send a new one', async () => {
  signedIn();
  renderIt();
  expect(screen.getByRole('heading', { level: 1, name: /check your inbox/i })).toBeInTheDocument();
  expect(await screen.findByText(testUser.email)).toBeInTheDocument();
  await userEvent.click(screen.getByRole('button', { name: 'Send a new link' }));
  expect(await screen.findByText('We sent a new link. Check your inbox.')).toBeInTheDocument();
});

test('explains the limit when a link was just sent', async () => {
  signedIn();
  server.use(http.post('*/api/auth/verify-email/resend', () => new HttpResponse(null, { status: 429 })));
  renderIt();
  await userEvent.click(screen.getByRole('button', { name: 'Send a new link' }));
  expect(await screen.findByRole('alert')).toHaveTextContent(/wait a minute/i);
});

test('says so when the email is already confirmed', async () => {
  signedIn();
  server.use(http.get('*/api/me', () => HttpResponse.json(testUser)));
  renderIt();
  expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
});

test('the emailed link confirms the email and leaves no token in the address bar', async () => {
  signedIn();
  let body: unknown;
  server.use(http.post('*/api/auth/verify-email', async ({ request }) => {
    body = await request.json();
    return new HttpResponse(null, { status: 204 });
  }));
  renderIt('/auth/verify-email?token=abc');
  expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
  expect(body).toEqual({ token: 'abc' });
  expect(screen.getByTestId('search')).toHaveTextContent(/^$/);
});

test('a link opened while signed out is confirmed after signing in', async () => {
  let body: unknown;
  server.use(http.post('*/api/auth/verify-email', async ({ request }) => {
    body = await request.json();
    return new HttpResponse(null, { status: 204 });
  }));
  renderIt('/auth/verify-email?token=abc');
  await userEvent.click(screen.getByRole('link', { name: 'Sign in' }));
  await userEvent.type(screen.getByLabelText(/email/i), testUser.email);
  await userEvent.type(screen.getByLabelText(/^password$/i), 'Str0ng-pass');
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
  expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
  expect(body).toEqual({ token: 'abc' });
});

test('an invalid link offers a new one', async () => {
  signedIn();
  verifyAnswers(400);
  renderIt('/auth/verify-email?token=old');
  expect(await screen.findByRole('heading', { name: "This link isn't valid" })).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Send a new link' })).toBeInTheDocument();
});

test('a server problem can be retried', async () => {
  signedIn();
  verifyAnswers(503);
  renderIt('/auth/verify-email?token=abc');
  const retry = await screen.findByRole('button', { name: 'Try again' });
  verifyAnswers(204);
  await userEvent.click(retry);
  expect(await screen.findByRole('heading', { name: 'Email confirmed' })).toBeInTheDocument();
});
