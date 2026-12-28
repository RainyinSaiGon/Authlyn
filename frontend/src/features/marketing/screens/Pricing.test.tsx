import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { Pricing } from './Pricing';

function renderPricing() {
  return render(
    <MemoryRouter>
      <Pricing />
    </MemoryRouter>
  );
}

describe('Pricing', () => {
  it('updates the example price and identifies self-hosting as the available option', async () => {
    renderPricing();
    expect(screen.getByText(/No subscriptions are sold here/)).toBeInTheDocument();
    await userEvent.click(screen.getByText('Yearly · save 18%'));
    expect(screen.getByText('$0.00984')).toBeInTheDocument();
    await userEvent.click(screen.getByText('Monthly'));
    expect(screen.getByText('$0.012')).toBeInTheDocument();
  });

  it('renders the main heading', () => {
    renderPricing();
    expect(screen.getByRole('heading', { level: 1 })).toBeInTheDocument();
  });

  it('renders the pricing eyebrow', () => {
    renderPricing();
    expect(screen.getByText('PRICING')).toBeInTheDocument();
  });

  it('renders the navigation landmark', () => {
    renderPricing();
    expect(screen.getByRole('navigation')).toBeInTheDocument();
  });

  it('renders all three tier names', () => {
    renderPricing();
    expect(screen.getByText('Build')).toBeInTheDocument();
    expect(screen.getByText('Team')).toBeInTheDocument();
    expect(screen.getByText('Scale')).toBeInTheDocument();
  });

  it('renders the billing segmented control', () => {
    renderPricing();
    expect(screen.getByText('Monthly')).toBeInTheDocument();
    expect(screen.getByText('Yearly · save 18%')).toBeInTheDocument();
  });
});
