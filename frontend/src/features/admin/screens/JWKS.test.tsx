import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { server } from '@/test/msw/server';
import { JWKS } from './JWKS';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><JWKS /></MemoryRouter>);
const URL_SHOWN = `${window.location.origin}/.well-known/jwks.json`;

test('shows the published key and its size', async () => {
  renderIt();
  expect(await screen.findByRole('heading', { name: 'authlyn-key-1' })).toBeInTheDocument();
  expect(screen.getByText('RS256 · sig · RSA 2048-bit')).toBeInTheDocument();
  expect(screen.getByRole('heading', { name: URL_SHOWN })).toBeInTheDocument();
});

test('copies the address', async () => {
  const user = userEvent.setup(); // installs a clipboard
  renderIt();
  await user.click(await screen.findByRole('button', { name: 'Copy URL' }));
  expect(await screen.findByText('Copied')).toBeInTheDocument();
  expect(await navigator.clipboard.readText()).toBe(URL_SHOWN);
});

test('says when the keys cannot be loaded', async () => {
  server.use(http.get('*/.well-known/jwks.json', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load the signing keys.");
});
