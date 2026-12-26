import AxeBuilder from '@axe-core/playwright';
import type { Page } from '@playwright/test';
import { APP_CODE } from './support/fakeBackend';
import { test, expect } from './support/fixtures';

const EMAIL = 'maya.tran@pagoda.dev';
const PASSWORD = 'Correct-horse-1';

async function signIn(page: Page) {
  await page.getByLabel('Email').fill(EMAIL);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
}

async function expectAccessible(page: Page) {
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
}

test('a user turns on two-step sign-in and signs in with a recovery code', async ({ page, backend }) => {
  backend.addUser(EMAIL, PASSWORD);
  await page.goto('/account/security');
  await signIn(page);

  await page.getByRole('button', { name: 'Set up' }).click();
  await page.getByRole('textbox', { name: 'Your password' }).fill(PASSWORD);
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('img', { name: /QR code/ })).toBeVisible();
  await expectAccessible(page);
  await page.getByLabel('Code from your app').fill(APP_CODE);
  await page.getByRole('button', { name: 'Turn on' }).click();
  const code = await page.getByRole('list', { name: 'Recovery codes' }).getByRole('listitem').first().innerText();
  await page.getByRole('button', { name: 'I saved them' }).click();

  backend.revokeAllSessions();
  await page.goto('/account/sessions');
  await signIn(page);
  await expect(page.getByRole('heading', { level: 1, name: 'Enter your code' })).toBeVisible();
  await expectAccessible(page);
  await page.getByLabel('Code from your authenticator app').fill('000000');
  await page.getByRole('button', { name: 'Verify' }).click();
  await expect(page.getByText(/That code is wrong/)).toBeVisible();

  await page.getByRole('button', { name: 'Use a recovery code' }).click();
  await page.getByLabel('Recovery code').fill(code);
  await page.getByRole('button', { name: 'Verify' }).click();
  await expect(page).toHaveURL(/\/account\/sessions$/);

  await page.goto('/account/security');
  await expect(page.getByText(/Recovery codes left: 7/)).toBeVisible();
});
