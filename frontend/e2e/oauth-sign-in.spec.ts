import AxeBuilder from '@axe-core/playwright';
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

test('a user takes back what they allowed, and the page has no WCAG 2.2 A/AA violations', async ({ page, backend }) => {
  backend.addUser(EMAIL, PASSWORD);
  await comeFromAcme(page);
  const signIn = async () => {
    await page.getByLabel('Email').fill(EMAIL);
    await page.getByLabel('Password').fill(PASSWORD);
    await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  };
  await signIn();
  await page.getByRole('button', { name: 'Allow' }).click();
  await expect(page.getByRole('heading', { name: 'Acme' })).toBeVisible();

  await page.goto('/account/apps');
  await signIn();
  await expect(page.getByRole('list', { name: 'What Acme can do' })).toContainText('Use email');
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);

  await page.getByRole('button', { name: 'Remove access for Acme' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Remove access' }).click();
  await expect(page.getByText(/no apps yet/i)).toBeVisible();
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
