import { test, expect } from './support/fixtures';

test.use({ viewport: { width: 320, height: 568 } });

test('small screens support sign-in, account navigation and key creation', async ({ page, backend }) => {
  const password = 'Correct-horse-1';
  backend.addUser('ada@example.com', password, 'Ada Nguyen', true);
  await page.goto('/auth/sign-in');
  await page.getByLabel('Email').fill('ada@example.com');
  const field = page.getByLabel('Password', { exact: true });
  await field.fill(password);
  const reveal = page.getByRole('button', { name: 'Show password' });
  await reveal.click();
  await expect(field).toHaveAttribute('type', 'text');
  await expect(field).toHaveValue(password);
  await reveal.click();
  await expect(field).toHaveAttribute('type', 'password');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();

  const toggle = page.getByRole('button', { name: 'Account settings' });
  await toggle.click();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Escape');
  await expect(toggle).toBeFocused();
  await expect(toggle).toHaveAttribute('aria-expanded', 'false');
  await toggle.click();
  await page.getByRole('navigation', { name: 'Account' }).getByText('API keys').click();

  const newKey = page.getByRole('button', { name: 'New API key' });
  await newKey.click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toBeInViewport({ ratio: 1 });
  expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
  await page.keyboard.press('Escape');
  await expect(newKey).toBeFocused();

  await page.getByRole('link', { name: 'Admin console' }).click();
  await page.getByRole('button', { name: 'Menu' }).click();
  await page.getByRole('navigation', { name: 'Admin' }).getByText('Sessions').click();
  await expect(page.getByText('This session')).toBeInViewport();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);
});

test('the sign-in chart exposes daily counts to keyboard users', async ({ page, backend }) => {
  backend.addUser('ada@example.com', 'Correct-horse-1', 'Ada Nguyen', true);
  await page.route('**/api/admin/stats*', route => route.fulfill({ json: {
    users: 2, newUsersLast7Days: 2, organizations: 1, activeSessions: 1, signInsLast24Hours: 8,
    signInsByDay: [{ date: '2026-01-01', count: 5 }, { date: '2026-01-02', count: 8 }],
    recentSignIns: [],
  } }));
  await page.goto('/auth/sign-in');
  await page.getByLabel('Email').fill('ada@example.com');
  await page.getByLabel('Password').fill('Correct-horse-1');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.getByRole('link', { name: 'Admin console' }).click();
  const chart = page.getByRole('slider', { name: 'Inspect sign-ins by day' });
  await expect(chart).toHaveAttribute('aria-valuetext', /8 sign-ins/);
  await chart.press('ArrowLeft');
  await expect(chart).toHaveAttribute('aria-valuetext', /5 sign-ins/);
});
