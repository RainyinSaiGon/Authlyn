import type { Page } from '@playwright/test';
import { test, expect } from './support/fixtures';

const EMAIL = 'maya.tran@pagoda.dev';
const PASSWORD = 'Correct-horse-1';
const CALLBACK = 'https://acme.example/callback';

/** What an application does to sign a user in. */
async function comeFromAcme(page: Page) {
  await page.route(`${CALLBACK}*`, (route) => route.fulfill({ contentType: 'text/html', body: '<h1>Acme</h1>' }));
  await page.goto(`/oauth2/authorize?${new URLSearchParams({
    response_type: 'code', client_id: 'acme-web', redirect_uri: CALLBACK, scope: 'openid email', state: 'acme-state',
  })}`);
}

test('a user signs in to another application and allows it', async ({ page, backend }) => {
  backend.addUser(EMAIL, PASSWORD);
  await comeFromAcme(page);

  await page.getByLabel('Email').fill(EMAIL);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Let Acme use your account?' })).toBeVisible();
  await expect(page.getByText(EMAIL)).toBeVisible();
  await page.getByRole('button', { name: 'Allow' }).click();

  await expect(page).toHaveURL(`${CALLBACK}?code=code-for-openid+email&state=acme-state`);
});

test('a new user signs up on the way and declines', async ({ page, backend }) => {
  void backend;
  await comeFromAcme(page);

  await page.getByRole('link', { name: 'Create one' }).click();
  await page.getByLabel('Email').fill(EMAIL);
  await page.getByLabel('Password', { exact: true }).fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await page.getByRole('button', { name: 'Cancel' }).click();

  await expect(page).toHaveURL(`${CALLBACK}?error=access_denied&state=acme-state`);
});
