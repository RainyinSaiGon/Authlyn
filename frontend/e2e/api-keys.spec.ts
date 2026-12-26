import AxeBuilder from '@axe-core/playwright';
import { test, expect } from './support/fixtures';

const PASSWORD = 'Correct-horse-1';

test('a user makes an API key, copies it and revokes it', async ({ page, backend }) => {
  backend.addUser('maya@pagoda.dev', PASSWORD);
  await page.goto('/account/keys');
  await page.getByLabel('Email').fill('maya@pagoda.dev');
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();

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
