import { render, screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminSettings } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Settings } from './Settings';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Settings /></MemoryRouter>);
const valueOf = async (label: string) => (await screen.findByText(label)).nextElementSibling;

test('shows how Authlyn is configured', async () => {
  renderIt();
  expect(await valueOf('Emails')).toHaveTextContent('Sent from Authlyn <no-reply@pagoda.dev>');
  expect(await valueOf('Social sign-in')).toHaveTextContent('GitHub, Google');
  expect(await valueOf('Two-step sign-in')).toHaveTextContent('Available');
  expect(await valueOf('Access token')).toHaveTextContent('15 minutes');
  expect(await valueOf('Signing key')).toHaveTextContent('Configured');
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
});

test('points out what is missing and which variable sets it', async () => {
  server.use(http.get('*/api/admin/settings', () => HttpResponse.json({
    ...adminSettings, emailFrom: null, twoStepSignIn: false, signInProviders: [], temporarySigningKey: true, trustedProxies: [],
  })));
  renderIt();
  expect(await valueOf('Emails')).toHaveTextContent('No email is sentAUTHLYN_MAIL_ENABLED');
  expect(await valueOf('Two-step sign-in')).toHaveTextContent('Not set upAUTHLYN_MFA_ENCRYPTION_KEY');
  expect(await valueOf('Social sign-in')).toHaveTextContent('None');
  expect(await valueOf('Signing key')).toHaveTextContent(/Temporary/);
});

test('says when the settings cannot be loaded', async () => {
  server.use(http.get('*/api/admin/settings', () => new HttpResponse(null, { status: 503 })));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load the settings.");
});
