import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router-dom';
import { ConnectedApps } from './ConnectedApps';
import { authorizedApplications } from '@/test/msw/handlers';
import { server } from '@/test/msw/server';

beforeEach(() => localStorage.setItem('authlyn.token', 'test-token'));
afterEach(() => localStorage.clear());

const renderConnectedApps = () => render(<MemoryRouter><ConnectedApps /></MemoryRouter>);

describe('ConnectedApps', () => {
  it('lists each application with what it can do', async () => {
    renderConnectedApps();
    const acme = await screen.findByRole('list', { name: 'What Acme can do' });
    expect(within(acme).getAllByRole('listitem').map((item) => item.textContent)).toEqual([
      'Know which Authlyn account is yours', 'See your email address',
    ]);
    expect(screen.getByRole('heading', { level: 2, name: 'Notes' })).toBeInTheDocument();
    expect(screen.queryByText('Sample data')).not.toBeInTheDocument();
  });

  it.each([204, 404])('removes an application after asking (server answers %i)', async (status) => {
    let apps = authorizedApplications;
    server.use(
      http.get('*/api/me/oauth/authorizations', () => HttpResponse.json(apps)),
      http.delete('*/api/me/oauth/authorizations/acme-web', () => {
        apps = apps.slice(1);
        return new HttpResponse(null, { status });
      })
    );
    const user = userEvent.setup();
    renderConnectedApps();

    await user.click(await screen.findByRole('button', { name: 'Remove access for Acme' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove access' }));

    await waitFor(() => expect(screen.queryByRole('heading', { name: 'Acme' })).not.toBeInTheDocument());
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Notes' })).toBeInTheDocument();
  });

  it('keeps the question open when removing fails', async () => {
    server.use(http.delete('*/api/me/oauth/authorizations/:id', () => new HttpResponse(null, { status: 500 })));
    const user = userEvent.setup();
    renderConnectedApps();
    await user.click(await screen.findByRole('button', { name: 'Remove access for Acme' }));
    const dialog = screen.getByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Remove access' }));
    expect(await within(dialog).findByRole('alert')).toBeInTheDocument();
  });

  it('says so when there are none, and when loading fails', async () => {
    server.use(http.get('*/api/me/oauth/authorizations', () => HttpResponse.json([])));
    const { unmount } = renderConnectedApps();
    expect(await screen.findByText(/no apps yet/i)).toBeInTheDocument();
    unmount();
    server.use(http.get('*/api/me/oauth/authorizations', () => new HttpResponse(null, { status: 500 })));
    renderConnectedApps();
    expect(await screen.findByRole('alert')).toHaveTextContent("We couldn't load your connected apps.");
  });
});
