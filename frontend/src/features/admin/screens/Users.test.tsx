import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminPage, adminUsers } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Users } from './Users';

beforeEach(signInAsAdmin);

const renderIt = (path = '/admin/users') =>
  render(<MemoryRouter initialEntries={[path]}><Users /></MemoryRouter>);

/** Records the query string of every users request. */
function recordSearches(totalPages = 1): string[] {
  const searches: string[] = [];
  server.use(http.get('*/api/admin/users', ({ request }) => {
    searches.push(new URL(request.url).search);
    return HttpResponse.json(adminPage(adminUsers, { totalPages }));
  }));
  return searches;
}

test('lists users from the API', async () => {
  renderIt();
  const maya = await screen.findByRole('row', { name: /Maya Tran/ });
  expect(within(maya).getByText('Admin')).toBeInTheDocument();
  expect(within(maya).getByText('Pagoda')).toBeInTheDocument();
  expect(within(maya).getByRole('link', { name: 'Maya Tran' })).toHaveAttribute('href', '/admin/users/user-1');
  // No display name: the email is the name, and it was never verified.
  const jon = screen.getByRole('row', { name: /jon@pagoda.dev/ });
  expect(within(jon).getByText('Unverified email')).toBeInTheDocument();
  expect(within(jon).getByText('Never')).toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent('2 users');
});

test('search, role and page are sent to the API, and a new search starts at page one', async () => {
  const searches = recordSearches(3);
  renderIt();
  await screen.findByRole('link', { name: 'Maya Tran' });

  await userEvent.click(screen.getByRole('button', { name: 'Next' }));
  await waitFor(() => expect(searches.at(-1)).toBe('?page=1&size=20'));
  await userEvent.type(screen.getByRole('searchbox', { name: 'Search users' }), ' a&b {Enter}');
  await waitFor(() => expect(searches.at(-1)).toBe('?page=0&size=20&q=a%26b'));
  await userEvent.click(screen.getByRole('button', { name: 'Admins' }));
  await waitFor(() => expect(searches.at(-1)).toBe('?page=0&size=20&q=a%26b&role=admin'));
});

test('the search is restored from the URL', async () => {
  const searches = recordSearches(5);
  renderIt('/admin/users?q=maya&role=user&page=2');
  expect(await screen.findByText('page 3 / 5')).toBeInTheDocument();
  expect(screen.getByRole('searchbox')).toHaveValue('maya');
  expect(searches).toEqual(['?page=2&size=20&q=maya&role=user']);
});

test('no matches shows an empty state that clears the filters', async () => {
  server.use(http.get('*/api/admin/users', ({ request }) =>
    HttpResponse.json(adminPage(new URL(request.url).searchParams.has('q') ? [] : adminUsers))));
  renderIt('/admin/users?q=nobody');
  await userEvent.click(await screen.findByRole('button', { name: 'Clear filters' }));
  expect(await screen.findByRole('link', { name: 'Maya Tran' })).toBeInTheDocument();
  expect(screen.getByRole('searchbox')).toHaveValue('');
});
