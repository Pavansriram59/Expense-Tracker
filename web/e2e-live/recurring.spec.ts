import { expect, test } from '@playwright/test';

test('a bill reminder remains expected until a user confirms payment', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('Synthetic recurring user');
  await page.getByLabel('Email').fill('recurring-' + crypto.randomUUID() + '@example.com');
  await page.getByLabel('Password').fill('Synthetic-test-123');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();

  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await page.getByRole('button', { name: 'Add account' }).click();
  await page.getByRole('dialog').getByLabel('Name', { exact: true }).fill('Synthetic bank');
  await page.getByLabel('Opening balance (INR)').fill('500');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Synthetic bank' })).toBeVisible();

  await page.goto('/recurring');
  await page.getByRole('button', { name: 'Create recurring schedule' }).click();
  await page.getByLabel('Name or merchant').fill('Synthetic electricity');
  await page.getByRole('combobox', { name: 'Account', exact: true }).click();
  await page.getByRole('option', { name: /Synthetic bank/ }).click();
  await page.getByLabel('Expected amount').fill('30');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  const expected = page.getByRole('row').filter({ hasText: 'Synthetic electricity' })
    .filter({ has: page.getByRole('cell', { name: 'Due', exact: true }) });
  await expect(expected).toBeVisible();
  await expect(page.getByRole('button', { name: 'Dismiss reminder' })).toBeVisible();

  await page.goto('/dashboard');
  await expect(page.getByText('No recent transactions')).toBeVisible();
  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Recurring payments' }).click();
  await expected.getByRole('button', { name: 'Confirm payment' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Save', exact: true }).click();
  await expect(expected).toHaveCount(0);
  await page.getByRole('button', { name: 'History', exact: true }).click();
  await expect(page.getByText(/\bPaid\b/)).toBeVisible();
  await page.goto('/dashboard');
  await expect(page.getByRole('row').filter({ hasText: 'Synthetic electricity' })).toBeVisible();
});
