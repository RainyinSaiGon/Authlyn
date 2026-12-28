import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { SSORedirect } from './SSORedirect';

function renderSSORedirect() {
  return render(
    <MemoryRouter>
      <SSORedirect />
    </MemoryRouter>
  );
}

describe('SSORedirect', () => {
  it('explains that this sign-in option is unavailable', () => {
    renderSSORedirect();
    expect(screen.getByRole('heading', { level: 1, name: 'Organization sign-in' })).toBeInTheDocument();
    expect(screen.getByText('Design preview')).toBeInTheDocument();
    expect(screen.getByText(/SAML sign-in is unavailable/)).toBeInTheDocument();
  });

  it('returns to the working sign-in form', () => {
    renderSSORedirect();
    expect(screen.getByRole('link', { name: 'Back to sign in' })).toHaveAttribute('href', '/auth/sign-in');
  });
});
