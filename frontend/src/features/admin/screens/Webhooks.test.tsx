import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { webhooks } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Webhooks } from './Webhooks';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Webhooks /></MemoryRouter>);
const click = async (name: string | RegExp) => userEvent.click(await screen.findByRole('button', { name }));

test('lists webhooks and the deliveries of the chosen one', async () => {
  renderIt();
  const [failed, waiting, delivered] = within(await screen.findByRole('list', { name: 'Deliveries' })).getAllByRole('listitem');
  expect(failed).toHaveTextContent(/user\.created.*No answer within 10 seconds · 6 attempts.*Failed/);
  expect(waiting).toHaveTextContent(/Answered 503 · next attempt.*Waiting/);
  expect(within(waiting!).queryByRole('button')).not.toBeInTheDocument();
  expect(delivered).toHaveTextContent(/Answered 202.*Delivered/);
  expect(screen.getByText('Hears about: Sessions, Users')).toBeInTheDocument();
  expect(screen.queryByText('Sample data')).not.toBeInTheDocument();

  await click(/audit\.pagoda\.dev.*Paused/);
  expect(await screen.findByText('Nothing sent yet')).toBeInTheDocument();
  expect(screen.queryByRole('button', { name: 'Send a test' })).not.toBeInTheDocument();
});

test('adds a webhook', async () => {
  const sent: unknown[] = [];
  server.use(
    http.get('*/api/admin/webhooks', () => HttpResponse.json(sent.length ? webhooks.slice(0, 1) : [])),
    http.post('*/api/admin/webhooks', async ({ request }) => {
      sent.push(await request.json());
      return HttpResponse.json(webhooks[0], { status: 201 });
    }),
  );
  renderIt();
  expect(await screen.findByText('No webhooks yet')).toBeInTheDocument();
  await click('New webhook');
  await userEvent.click(screen.getByRole('checkbox', { name: /^Users/ }));
  await click('Save webhook');
  expect(await screen.findByText(/Enter a full address/)).toBeInTheDocument();
  expect(screen.getByText('Choose at least one')).toBeInTheDocument();

  await userEvent.type(screen.getByLabelText('Address'), 'https://crm.pagoda.dev/hooks');
  await userEvent.click(screen.getByRole('checkbox', { name: /^Roles/ }));
  await click('Save webhook');
  expect(await screen.findByRole('heading', { name: 'https://crm.pagoda.dev/hooks' })).toBeInTheDocument();
  expect(sent).toEqual([{ url: 'https://crm.pagoda.dev/hooks', events: ['role.*'], enabled: true }]);
});

test('says why an address was not accepted', async () => {
  server.use(http.put('*/api/admin/webhooks/webhook-1', () => new HttpResponse(null, { status: 400 })));
  renderIt();
  await click('Edit…');
  await click('Save webhook');
  expect(await screen.findByRole('alert')).toHaveTextContent(/must start with https/);
});

test('sends a test event and sends a failed one again', async () => {
  const sent: string[] = [];
  server.use(http.post('*/api/admin/webhooks/*', ({ request }) => {
    sent.push(new URL(request.url).pathname);
    return new HttpResponse(null, { status: 202 });
  }));
  renderIt();
  await click('Send a test');
  expect(await screen.findByText(/Test event queued/)).toBeInTheDocument();
  await click('Send again: user.created');
  expect(sent).toEqual([
    '/api/admin/webhooks/webhook-1/test', '/api/admin/webhooks/webhook-1/deliveries/delivery-1/resend',
  ]);
});

test('pauses and deletes a webhook after asking', async () => {
  const sent: unknown[] = [];
  server.use(
    http.put('*/api/admin/webhooks/webhook-1', async ({ request }) => {
      sent.push(await request.json());
      return HttpResponse.json(webhooks[0]);
    }),
    http.delete('*/api/admin/webhooks/webhook-1', () => {
      sent.push('deleted');
      return new HttpResponse(null, { status: 204 });
    }),
  );
  renderIt();
  await click('Pause…');
  await click('Pause webhook');
  await click('Delete…');
  await click('Delete webhook');
  expect(sent).toEqual([{ url: webhooks[0]!.url, events: webhooks[0]!.events, enabled: false }, 'deleted']);
});
