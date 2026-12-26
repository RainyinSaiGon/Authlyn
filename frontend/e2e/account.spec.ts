import { test, expect } from './support/fixtures';

const EMAIL = 'maya.tran@pagoda.dev';
const PASSWORD = 'Correct-horse-1';
const IPHONE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1';
const FIREFOX = 'Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0';

test.beforeEach(async ({ page, backend }) => {
  backend.addUser(EMAIL, PASSWORD, 'Maya Tran');
  await page.goto('/auth/sign-in');
  await page.getByLabel('Email').fill(EMAIL);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Maya Tran' })).toBeVisible();
});

test('a new display name is still there after a reload', async ({ page }) => {
  await page.getByLabel('Display name').fill('Maya T.');
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Saved')).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { level: 1, name: 'Maya T.' })).toBeVisible();
});

test('the user signs out one other device, then all the rest, and stays signed in', async ({ page, backend }) => {
  for (const device of [IPHONE, FIREFOX, FIREFOX]) backend.signInElsewhere(EMAIL, device);
  await page.getByRole('link', { name: 'Sessions' }).click();
  await expect(page.getByRole('heading', { level: 1, name: '4 active sessions' })).toBeVisible();

  await page.getByRole('button', { name: /Sign out Safari · iOS/ }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Sign out' }).click();
  await expect(page.getByRole('heading', { level: 1, name: '3 active sessions' })).toBeVisible();

  await page.getByRole('button', { name: 'Sign out all others' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Sign out others' }).click();
  await expect(page.getByRole('heading', { level: 1, name: '1 active session' })).toBeVisible();

  await page.reload();
  await expect(page.getByText('This device')).toBeVisible();
});
