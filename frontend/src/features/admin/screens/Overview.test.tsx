import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminStats } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Overview } from './Overview';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Overview /></MemoryRouter>);

test('shows the counts, daily sign-ins and recent sign-ins from the API', async () => {
  renderIt();
  expect(await screen.findByText('1,247')).toBeInTheDocument();
  expect(screen.getByText('+42 in 7 days')).toBeInTheDocument();
  expect(screen.getByText('214')).toBeInTheDocument();
  expect(screen.getByRole('row', { name: '26 Dec 9' })).toBeInTheDocument();
  expect(screen.getByRole('link', { name: 'Maya Tran' })).toHaveAttribute('href', '/admin/users/user-1');
});

test('changing the time range asks the API for that many days', async () => {
  const asked: (string | null)[] = [];
  server.use(http.get('*/api/admin/stats', ({ request }) => {
    asked.push(new URL(request.url).searchParams.get('days'));
    return HttpResponse.json(adminStats);
  }));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: '90d' }));
  await vi.waitFor(() => expect(asked).toEqual(['30', '90']));
});

test('an empty platform says so instead of drawing an empty chart', async () => {
  server.use(http.get('*/api/admin/stats', () => HttpResponse.json({
    ...adminStats, signInsByDay: [{ date: '2026-12-26', count: 0 }], recentSignIns: [],
  })));
  renderIt();
  expect(await screen.findByText('No sign-ins in this period.')).toBeInTheDocument();
  expect(screen.getByText('Nobody has signed in yet.')).toBeInTheDocument();
});

test('a failed load can be retried', async () => {
  server.use(http.get('*/api/admin/stats', () => new HttpResponse(null, { status: 500 }), { once: true }));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load the overview.");
  await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
  expect(await screen.findByText('1,247')).toBeInTheDocument();
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
});

test('says so when the admin role was taken away', async () => {
  server.use(http.get('*/api/admin/stats', () => new HttpResponse(null, { status: 403 })));
  renderIt();
  expect(await screen.findByRole('alert')).toHaveTextContent('Your account no longer has admin access.');
});
