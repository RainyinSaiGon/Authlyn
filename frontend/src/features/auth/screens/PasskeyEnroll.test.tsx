import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { PasskeyEnroll } from './PasskeyEnroll';

function renderPasskeyEnroll() {
  return render(
    <MemoryRouter>
      <PasskeyEnroll />
    </MemoryRouter>
  );
}

describe('PasskeyEnroll', () => {
  it('explains that this sign-in option is unavailable', () => {
    renderPasskeyEnroll();
    expect(screen.getByRole('heading', { level: 1, name: 'Passkeys' })).toBeInTheDocument();
    expect(screen.getByText('Design preview')).toBeInTheDocument();
    expect(screen.getByText(/Passkey enrollment is unavailable/)).toBeInTheDocument();
  });

  it('returns to the working sign-in form', () => {
    renderPasskeyEnroll();
    expect(screen.getByRole('link', { name: 'Back to sign in' })).toHaveAttribute('href', '/auth/sign-in');
  });
});
