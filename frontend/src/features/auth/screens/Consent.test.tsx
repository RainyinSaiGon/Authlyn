import { render, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { Consent } from './Consent';
import { OAuthError } from './OAuthError';
import { consentDetails } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';

const URL_FROM_BACKEND = '/oauth/consent?scope=openid%20email&client_id=acme-web&state=state-1';

const renderConsent = (url = URL_FROM_BACKEND) =>
  render(<MemoryRouter initialEntries={[url]}><Consent /></MemoryRouter>);

function answerOf(button: string) {
  const form = screen.getByRole<HTMLButtonElement>('button', { name: button }).form!;
  expect(form.method).toBe('post');
  expect(new URL(form.action).pathname).toBe('/oauth2/authorize');
  return [...new FormData(form).entries()];
}

describe('Consent', () => {
  it('names the application, the account and every permission', async () => {
    let query: URLSearchParams | undefined;
    server.use(
      http.get('*/api/public/oauth/consent-details', ({ request }) => {
        query = new URL(request.url).searchParams;
        return HttpResponse.json(consentDetails);
      })
    );
    renderConsent();

    expect(await screen.findByRole('heading', { level: 1, name: 'Let Acme use your account?' })).toBeInTheDocument();
    expect(Object.fromEntries(query!)).toEqual({ client_id: 'acme-web', scope: 'openid email' });
    expect(screen.getByText('acme-web')).toBeVisible();
    expect(screen.getByText('maya.tran@pagoda.dev')).toBeInTheDocument();
    const permissions = within(screen.getByRole('list', { name: /acme will be able to/i })).getAllByRole('listitem');
    expect(permissions.map((p) => p.textContent)).toEqual([
      'Know which Authlyn account is yours (already allowed)', 'See your email address',
    ]);
  });

  it('answers with every scope when allowed and with none when cancelled', async () => {
    renderConsent();
    await screen.findByRole('button', { name: 'Allow' });

    expect(answerOf('Allow')).toEqual([
      ['client_id', 'acme-web'], ['state', 'state-1'], ['scope', 'openid'], ['scope', 'email'],
    ]);
    expect(answerOf('Cancel')).toEqual([['client_id', 'acme-web'], ['state', 'state-1']]);
  });

  it('offers no answer once the sign-in has ended', async () => {
    server.use(http.get('*/api/public/oauth/consent-details', () => HttpResponse.json({ ...consentDetails, signedInAs: null })));
    renderConsent();
    expect(await screen.findByRole('heading', { name: /no longer signed in/i })).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('explains an unknown application and a missing request', async () => {
    server.use(http.get('*/api/public/oauth/consent-details', () => new HttpResponse(null, { status: 404 })));
    const { unmount } = renderConsent();
    expect(await screen.findByRole('alert')).toHaveTextContent('This application is not available.');
    unmount();
    renderConsent('/oauth/consent?client_id=acme-web&scope=openid');
    expect(screen.getByRole('alert')).toHaveTextContent(/opened without a request/i);
  });
});

describe('OAuthError', () => {
  it('explains the error without showing text from the address', () => {
    render(
      <MemoryRouter initialEntries={['/oauth/error?error=invalid_request&error_description=Call+555-0100']}>
        <OAuthError />
      </MemoryRouter>
    );
    expect(screen.getByRole('alert')).toHaveTextContent(/may not be registered here/i);
    expect(screen.queryByText(/555/)).not.toBeInTheDocument();
  });

  it('says that signing out failed', () => {
    render(<MemoryRouter initialEntries={['/oauth/error?error=invalid_logout_request']}><OAuthError /></MemoryRouter>);
    expect(screen.getByRole('heading', { name: "Can't sign you out" })).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent(/may still be signed in/i);
  });
});
