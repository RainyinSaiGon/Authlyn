import AxeBuilder from '@axe-core/playwright';
import type { Page } from '@playwright/test';
import { test, expect } from './support/fixtures';

const PASSWORD = 'Correct-horse-1';

async function signIn(page: Page, email: string) {
  await page.goto('/auth/sign-in');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await expect(page).toHaveURL(/\/account\/profile$/);
}

test('an admin finds a user and revokes their session, which signs them out', async ({ page, browser, backend }) => {
  backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  backend.addUser('maya@pagoda.dev', PASSWORD, 'Maya Tran');

  const mayasContext = await browser.newContext();
  await backend.install(mayasContext);
  const mayasPage = await mayasContext.newPage();
  await signIn(mayasPage, 'maya@pagoda.dev');

  await signIn(page, 'admin@pagoda.dev');
  await page.goto('/admin');
  await expect(page.getByRole('definition').first()).toHaveText('2'); // users

  await page.getByRole('navigation', { name: 'Admin' }).getByRole('link', { name: 'Users' }).click();
  await page.getByRole('table').getByRole('link', { name: 'Maya Tran' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Maya Tran' })).toBeVisible();

  await page.getByRole('tab', { name: 'Sessions' }).click();
  await page.getByRole('button', { name: /^Revoke/ }).click();
  await page.getByRole('button', { name: 'Revoke session' }).click();
  await expect(page.getByText('No active sessions')).toBeVisible();

  await page.getByRole('navigation', { name: 'Admin' }).getByRole('link', { name: 'Audit Log' }).click();
  await expect(page.getByRole('row', { name: /session\.admin_revoked.*Ada Admin.*Maya Tran/ })).toBeVisible();

  await mayasPage.reload();
  await expect(mayasPage).toHaveURL(/\/auth\/sign-in$/);
  await mayasContext.close();
});

test('an admin turns off two-step sign-in for a user who lost their phone', async ({ page, backend }) => {
  backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  const maya = backend.addUser('maya@pagoda.dev', PASSWORD, 'Maya Tran');
  maya.mfa = 'on';

  await signIn(page, 'admin@pagoda.dev');
  await page.goto(`/admin/users/${maya.userId}`);
  await page.getByRole('button', { name: 'Turn off two-step sign-in' }).click();
  await page.getByRole('button', { name: 'Turn off', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Turn off two-step sign-in' })).toBeHidden();

  await page.evaluate(() => localStorage.clear());
  await signIn(page, 'maya@pagoda.dev');
});

test('an admin adds a webhook, tests it, pauses it and deletes it', async ({ page, backend }) => {
  backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  await signIn(page, 'admin@pagoda.dev');
  await page.goto('/admin/webhooks');
  await page.getByRole('button', { name: 'New webhook' }).click();
  await page.getByLabel('Address').fill('https://crm.pagoda.dev/hooks');
  await page.getByRole('button', { name: 'Save webhook' }).click();

  await page.getByRole('button', { name: 'Send a test' }).click();
  await expect(page.getByRole('list', { name: 'Deliveries' })).toContainText('webhook.test');
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);

  await page.getByRole('button', { name: 'Pause…' }).click();
  await page.getByRole('button', { name: 'Pause webhook' }).click();
  await expect(page.getByRole('button', { name: 'Turn on' })).toBeVisible();
  await page.getByRole('button', { name: 'Delete…' }).click();
  await page.getByRole('button', { name: 'Delete webhook' }).click();
  await expect(page.getByText('No webhooks yet')).toBeVisible();
});

test('an admin registers an application, saves its secret, disables it and deletes it', async ({ page, backend }) => {
  backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  await signIn(page, 'admin@pagoda.dev');
  await page.goto('/admin/apps');
  await page.getByRole('link', { name: 'New application' }).click();

  await page.getByRole('radio', { name: /Website with a server/ }).check();
  await page.getByLabel('Client ID').fill('acme-web');
  await page.getByLabel('Name', { exact: true }).fill('Acme');
  await page.getByLabel('Redirect URIs', { exact: true }).fill('https://acme.example/callback');
  await page.getByRole('button', { name: 'Register application' }).click();
  await expect(page.getByRole('region', { name: 'Client secret' }).getByText(/^secret-/)).toBeVisible();
  await page.getByRole('link', { name: "I've copied it" }).click();

  await expect(page.getByRole('heading', { level: 1, name: 'Acme' })).toBeVisible();
  await expect(page.getByText(/^secret-/)).toHaveCount(0);
  await page.getByRole('button', { name: 'Disable…' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Disable' }).click();
  await expect(page.getByText('Disabled')).toBeVisible();

  await page.getByRole('button', { name: 'Delete…' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete application' }).click();
  await expect(page).toHaveURL(/\/admin\/apps$/);
  await expect(page.getByText('No applications yet')).toBeVisible();
});

test('an ordinary user is sent away from the admin console', async ({ page, backend }) => {
  backend.addUser('maya@pagoda.dev', PASSWORD, 'Maya Tran');
  await signIn(page, 'maya@pagoda.dev');
  await page.goto('/admin/users');
  await expect(page).toHaveURL(/\/$/);
  expect(backend.count('GET /api/admin/users')).toBe(0);
});

test('the connected admin pages have no WCAG 2.2 A/AA violations in a real browser', async ({ page, backend }) => {
  const admin = backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  await signIn(page, admin.email);
  for (const path of ['/admin', '/admin/users', `/admin/users/${admin.userId}`, '/admin/sessions', '/admin/keys', '/admin/settings', '/admin/webhooks',
    '/admin/orgs', '/admin/roles', '/admin/audit', '/admin/jwks', '/admin/apps', '/admin/new-app']) {
    await page.goto(path);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.locator('[aria-busy="true"]')).toHaveCount(0);
    const results = await new AxeBuilder({ page })
      .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
      .analyze();
    expect(results.violations.map((v) => `${path} ${v.id}: ${v.help}`)).toEqual([]);
  }
});
