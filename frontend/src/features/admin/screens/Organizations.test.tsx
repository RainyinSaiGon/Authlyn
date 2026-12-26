import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { signInAsAdmin } from '@/test/adminToken';
import { adminOrganizations, adminPage } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';
import { Organizations } from './Organizations';

beforeEach(signInAsAdmin);

const renderIt = () => render(<MemoryRouter><Organizations /></MemoryRouter>);

test('lists organizations from the API', async () => {
  renderIt();
  expect(await screen.findByRole('heading', { name: 'Pagoda' })).toBeInTheDocument();
  expect(screen.getByText('pagoda-prod')).toBeInTheDocument();
  expect(screen.getByText('1,204 members')).toBeInTheDocument();
  expect(screen.getByText('1 role')).toBeInTheDocument();
  expect(screen.getByRole('status')).toHaveTextContent('1 organization');
});

test('Next asks the API for the next page', async () => {
  server.use(http.get('*/api/admin/organizations', ({ request }) => {
    const page = Number(new URL(request.url).searchParams.get('page'));
    return HttpResponse.json(adminPage([{ ...adminOrganizations[0]!, name: `Org on page ${page}` }], { page, totalPages: 2 }));
  }));
  renderIt();
  await userEvent.click(await screen.findByRole('button', { name: 'Next' }));
  expect(await screen.findByRole('heading', { name: 'Org on page 1' })).toBeInTheDocument();
});

test('says so when there are none', async () => {
  server.use(http.get('*/api/admin/organizations', () => HttpResponse.json(adminPage([]))));
  renderIt();
  expect(await screen.findByText('No organizations yet')).toBeInTheDocument();
});
