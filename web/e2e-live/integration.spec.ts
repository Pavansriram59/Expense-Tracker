import { expect, Page, test } from '@playwright/test';

async function select(page: Page, label: string, option: string) {
  await page.getByRole('combobox', { name: label, exact: true }).click();
  await page.getByRole('option', { name: option, exact: true }).click();
}

async function account(page: Page, name: string, amount: string) {
  await page.getByRole('button', { name: 'Add account' }).click();
  await page.getByLabel('Name', { exact: true }).fill(name);
  await page.getByLabel('Opening balance (INR)').fill(amount);
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name })).toBeVisible();
}

test('real session and financial workflows through Angular and FastAPI', async ({ page, context }) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await page.goto('/accounts');
  await expect(page).toHaveURL(/login$/);
  await page.getByRole('link', { name: 'Create account' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Browser Demo');
  const email = 'browser-' + crypto.randomUUID() + '@example.com';
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('Synthetic-preview-123');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page.getByText('No recent transactions')).toBeVisible();
  expect(await context.cookies()).toEqual(expect.arrayContaining([
    expect.objectContaining({ name: '__Host-canopy-refresh', httpOnly: true, secure: true, sameSite: 'Strict' }),
  ]));
  expect(await page.evaluate(() => Object.keys(localStorage))).toEqual(['canopy-theme']);
  await page.reload();
  await expect(page.getByText('No recent transactions')).toBeVisible();

  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await expect(page.getByText('No accounts yet')).toBeVisible();
  await account(page, 'Demo bank', '5000');
  await account(page, 'Demo wallet', '50');
  const wallet = page.getByRole('article').filter({ hasText: 'Demo wallet' });
  await wallet.getByRole('button', { name: 'Edit' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Demo reserve');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Demo reserve' })).toBeVisible();

  await page.getByRole('link', { name: 'Categories' }).click();
  await expect(page.getByText('Shopping', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Add category' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Demo cinema');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.getByRole('listitem').filter({ hasText: 'Demo cinema' }).getByRole('button', { name: 'Edit' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Cinema');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Cinema', { exact: true })).toBeVisible();

  await page.getByRole('link', { name: 'Transactions', exact: true }).click();
  await page.getByRole('button', { name: 'Add transaction' }).click();
  await page.getByLabel('Description').fill('Matinee ticket');
  await page.getByLabel('Amount', { exact: true }).fill('150.50');
  await select(page, 'Account', 'Demo bank');
  await select(page, 'Category', 'Cinema · Expense');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.getByRole('button', { name: 'Edit Matinee ticket' }).click();
  await page.getByLabel('Amount', { exact: true }).fill('175.50');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Matinee ticket' })).toContainText('₹175.50');

  await page.getByRole('button', { name: 'Transfer funds' }).click();
  const transfer = page.getByRole('dialog');
  await transfer.getByLabel('Amount', { exact: true }).fill('100');
  await select(page, 'Account', 'Demo bank');
  await select(page, 'Destination account', 'Demo reserve');
  await transfer.getByRole('button', { name: 'Transfer funds' }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Account transfer' })).toContainText('Demo reserve');

  await page.getByRole('link', { name: 'Overview' }).click();
  await expect(page.getByText('₹4,874.50', { exact: true })).toBeVisible();
  await expect(page.getByText('Cinema ₹175.50')).toBeVisible();
  await expect(page.locator('canvas')).toHaveCount(2);
  if (process.env['EVIDENCE_SCREENSHOTS'] === '1') {
    await page.screenshot({ path: '../evidence/phase-05/5b/dashboard-api.png', fullPage: true });
  }

  await page.getByRole('link', { name: 'Transactions', exact: true }).click();
  await page.getByLabel('Search transactions').fill('Matinee');
  await page.getByRole('button', { name: 'Void Matinee ticket' }).click();
  await page.getByRole('button', { name: 'Void transaction', exact: true }).click();
  await expect(page.getByText('No matching transactions')).toBeVisible();
  await select(page, 'Status', 'Include voided');
  await expect(page.getByRole('row').filter({ hasText: 'Matinee ticket' })).toContainText('Voided');

  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  const reserve = page.getByRole('article').filter({ hasText: 'Demo reserve' });
  await reserve.getByRole('button', { name: 'Archive' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Archive' }).click();
  await expect(reserve.getByText('Archived')).toBeVisible();
  await page.getByRole('button', { name: 'Profile menu' }).click();
  await page.getByRole('menuitem', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/login$/);
  expect((await context.cookies()).some(cookie => cookie.name === '__Host-canopy-refresh')).toBe(false);
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/login$/);
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('Synthetic-preview-123');
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();
});
