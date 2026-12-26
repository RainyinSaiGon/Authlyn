import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { mfaOff, mfaOn, recoveryCodes } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { TwoStepSection } from './TwoStepSection';

beforeEach(() => localStorage.setItem('authlyn.token', 'test-token'));
afterEach(() => localStorage.clear());

const click = (name: string) => userEvent.click(screen.getByRole('button', { name }));

/** Reports what the server would after `path` was called. */
function changesOn(path: string, before: typeof mfaOff, after: typeof mfaOff, answer: () => Response) {
  const sent: unknown[] = [];
  server.use(
    http.post(`*/api/auth/mfa/${path}`, async ({ request }) => {
      sent.push(await request.json());
      return answer();
    }),
    http.get('*/api/auth/mfa', () => HttpResponse.json(sent.length ? after : before)),
  );
  return sent;
}

test('turns on with the password, a QR code and a code from the app, then shows the recovery codes', async () => {
  const onChanged = vi.fn();
  const sent = changesOn('totp/confirm', mfaOff, mfaOn, () => HttpResponse.json({ recoveryCodes }));
  render(<TwoStepSection hasPassword onChanged={onChanged} />);

  await userEvent.click(await screen.findByRole('button', { name: 'Set up' }));
  await userEvent.type(screen.getByLabelText('Your password'), 'Correct-horse-1');
  await click('Continue');

  expect(await screen.findByRole('img', { name: 'QR code for your authenticator app' })).toBeInTheDocument();
  expect(screen.getByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument();
  await userEvent.type(screen.getByLabelText('Code from your app'), '123456');
  await click('Turn on');

  const codes = within(await screen.findByRole('list', { name: 'Recovery codes' })).getAllByRole('listitem');
  expect(codes.map((c) => c.textContent)).toEqual(recoveryCodes);
  expect(sent).toEqual([{ code: '123456' }]);
  expect(onChanged).toHaveBeenCalledOnce();

  await click('I saved them');
  expect(screen.getByText(/Recovery codes left: 8/)).toBeInTheDocument();
  expect(screen.queryByText(recoveryCodes[0]!)).not.toBeInTheDocument();
});

test('a wrong password or code is shown on its field', async () => {
  server.use(http.post('*/api/auth/mfa/totp/enroll', () => new HttpResponse(null, { status: 403 }), { once: true }));
  server.use(http.post('*/api/auth/mfa/totp/confirm', () => new HttpResponse(null, { status: 403 })));
  render(<TwoStepSection hasPassword onChanged={() => {}} />);
  await userEvent.click(await screen.findByRole('button', { name: 'Set up' }));
  await userEvent.type(screen.getByLabelText('Your password'), 'x');
  await click('Continue');
  expect(await screen.findByText('That is not your password')).toBeInTheDocument();
  await click('Continue');
  await userEvent.type(await screen.findByLabelText('Code from your app'), '000000');
  await click('Turn on');
  expect(await screen.findByText(/That code is wrong/)).toBeInTheDocument();
});

test('an account without a password goes straight to the QR code', async () => {
  render(<TwoStepSection hasPassword={false} onChanged={() => {}} />);
  await userEvent.click(await screen.findByRole('button', { name: 'Set up' }));
  expect(await screen.findByRole('img', { name: /QR code/ })).toBeInTheDocument();
});

test('turns off with a code', async () => {
  const sent = changesOn('totp/disable', mfaOn, mfaOff, () => new HttpResponse(null, { status: 204 }));
  render(<TwoStepSection hasPassword onChanged={() => {}} />);
  await userEvent.click(await screen.findByRole('button', { name: 'Turn off' }));
  await userEvent.type(screen.getByLabelText('Code from your app, or a recovery code'), recoveryCodes[0]!);
  await click('Turn off');
  expect(await screen.findByRole('button', { name: 'Set up' })).toBeInTheDocument();
  expect(sent).toEqual([{ code: recoveryCodes[0] }]);
});

test('replaces the recovery codes', async () => {
  server.use(http.get('*/api/auth/mfa', () => HttpResponse.json(mfaOn)));
  render(<TwoStepSection hasPassword onChanged={() => {}} />);
  await userEvent.click(await screen.findByRole('button', { name: 'New recovery codes' }));
  await userEvent.type(screen.getByLabelText('Code from your app, or a recovery code'), '123456');
  await click('Get new codes');
  expect(await screen.findByText(recoveryCodes[1]!)).toBeInTheDocument();
});

test('says so when the server has no encryption key', async () => {
  server.use(http.get('*/api/auth/mfa', () => HttpResponse.json({ ...mfaOff, available: false })));
  render(<TwoStepSection hasPassword onChanged={() => {}} />);
  expect(await screen.findByText(/not set up on this server/)).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Set up' })).not.toBeInTheDocument();
});
