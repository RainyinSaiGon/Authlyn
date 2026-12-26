import AxeBuilder from '@axe-core/playwright';
import type { Page } from '@playwright/test';
import { test, expect } from './support/fixtures';

const PASSWORD = 'Correct-horse-1';

async function openSignedIn(page: Page, path: string, email: string) {
  await page.goto(path);
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
}

test('a user makes an API key, copies it and revokes it', async ({ page, backend }) => {
  backend.addUser('maya@pagoda.dev', PASSWORD);
  await openSignedIn(page, '/account/keys', 'maya@pagoda.dev');

  await page.getByRole('button', { name: 'New API key' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Backup script');
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'])
    .analyze();
  expect(results.violations.map((v) => `${v.id}: ${v.help}`)).toEqual([]);
  await page.getByRole('button', { name: 'Make key' }).click();
  await expect(page.getByText(/^ak_/).first()).toBeVisible();
  await page.getByRole('button', { name: "I've copied it" }).click();

  await page.getByRole('button', { name: 'Revoke Backup script' }).click();
  await page.getByRole('button', { name: 'Revoke key' }).click();
  await expect(page.getByText(/No keys yet/)).toBeVisible();
});

test("an admin finds a user's API key and revokes it", async ({ page, backend }) => {
  backend.addUser('maya@pagoda.dev', PASSWORD, 'Maya Tran');
  backend.addUser('admin@pagoda.dev', PASSWORD, 'Ada Admin', true);
  await openSignedIn(page, '/account/keys', 'maya@pagoda.dev');
  await page.getByRole('button', { name: 'New API key' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Backup script');
  await page.getByRole('button', { name: 'Make key' }).click();
  await expect(page.getByRole('button', { name: "I've copied it" })).toBeVisible();

  await page.evaluate(() => localStorage.clear());
  await openSignedIn(page, '/auth/sign-in', 'admin@pagoda.dev');
  await expect(page).toHaveURL(/\/account\/profile$/);
  await page.goto('/admin/keys');
  await page.getByRole('button', { name: 'Revoke Backup script of Maya Tran' }).click();
  await page.getByRole('button', { name: 'Revoke key' }).click();
  await expect(page.getByText('No API keys on this page')).toBeVisible();
});
