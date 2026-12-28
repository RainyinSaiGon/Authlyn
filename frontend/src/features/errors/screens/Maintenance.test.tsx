import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { Maintenance } from './Maintenance';

test('renders heading', () => {
  render(<MemoryRouter><Maintenance /></MemoryRouter>);
  expect(screen.getByText('Under maintenance')).toBeInTheDocument();
});

test('offers a fresh request to the homepage', () => {
  render(<MemoryRouter><Maintenance /></MemoryRouter>);
  expect(screen.getByRole('link', { name: 'Try again' })).toHaveAttribute('href', '/');
});
