import { expect, Page, test } from '@playwright/test';

async function demo(page: Page) {
  await page.goto('/dashboard');
  await expect(page).toHaveURL(/login$/);
  await expect(page).toHaveTitle('Log in | TrueSpend');
  await expect(page.getByText('TrueSpend', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Explore demo' }).click();
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();
}

async function select(page: Page, label: string, option: string) {
  await page.getByRole('combobox', { name: label, exact: true }).click();
  await page.getByRole('option', { name: option, exact: true }).click();
}

test('desktop dashboard, pending review, and account and category editors', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await demo(page);
  await expect(page.getByRole('link', { name: 'TrueSpend', exact: true })).toBeVisible();
  await expect(page.locator('app-chart:not(.compact) canvas')).toHaveCount(2);
  if (process.env['EVIDENCE_SCREENSHOTS'] === '1') await page.screenshot({ path: '../evidence/phase-05/dashboard-light.png', fullPage: true });
  await page.getByRole('link', { name: '2 pending' }).click();
  await expect(page.getByText('Paper & Pine Books')).toBeVisible();
  await page.getByRole('button', { name: 'Review Paper & Pine Books' }).click();
  await page.getByRole('button', { name: 'Post transaction', exact: true }).click();
  await expect(page.getByText('Paper & Pine Books')).toHaveCount(0);
  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await page.getByRole('button', { name: 'Add account' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Travel cash');
  await select(page, 'Account type', 'Cash');
  await page.getByLabel('Opening balance (INR)').fill('1234.50');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  const account = page.getByRole('article').filter({ hasText: 'Travel cash' });
  await expect(account).toContainText('₹1,234.50');
  await account.getByRole('button', { name: 'Edit' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Trip cash');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Trip cash' })).toBeVisible();
  await page.getByRole('link', { name: 'Categories' }).click();
  await page.getByRole('button', { name: 'Add category' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Weekend trips');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Weekend trips')).toBeVisible();
});

test('mobile dark layout, budget, custom and equal splits, and settlement', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await demo(page);
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await expect(page.locator('app-chart:not(.compact) canvas')).toHaveCount(2);
  expect(await page.locator('body').evaluate(body => body.scrollWidth)).toBe(390);
  if (process.env['EVIDENCE_SCREENSHOTS'] === '1') await page.screenshot({ path: '../evidence/phase-05/dashboard-mobile-dark.png', fullPage: true });
  await page.getByRole('button', { name: 'Menu', exact: true }).click();
  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Budgets', exact: true }).click();
  await page.getByRole('button', { name: 'Create budget' }).click();
  await select(page, 'Category', 'Housing');
  await page.getByLabel('Limit (INR)').fill('30000');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Housing' })).toBeVisible();
  await page.getByRole('button', { name: 'Menu', exact: true }).click();
  await page.getByRole('link', { name: 'Split expenses' }).click();
  await page.getByRole('button', { name: 'New split' }).click();
  await select(page, 'Posted expense', 'Neighbourhood Market · ₹2,480');
  await page.getByRole('checkbox', { name: 'Anika Rao' }).check();
  await expect(page.getByText('Your share:')).toContainText('₹1,240');
  await select(page, 'Split method', 'Custom amounts');
  await page.getByLabel('Anika Rao (INR)').fill('600');
  await page.getByRole('button', { name: 'Save split' }).click();
  await page.getByRole('button', { name: 'Settle Anika Rao for Neighbourhood Market' }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Anika Rao' }).first()).toContainText('₹600');
});

test('registration, settings and reset placeholder', async ({ page }) => {
  await page.goto('/login');
  await page.getByRole('link', { name: 'Forgot password?' }).click();
  await expect(page.getByRole('heading', { name: 'Reset password' })).toBeVisible();
  const email = page.getByRole('textbox', { name: 'Email', exact: true });
  await email.fill('test@example.test');
  await expect(email).toHaveValue('test@example.test');
  await page.getByRole('button', { name: 'Preview reset' }).click();
  await expect(page.getByRole('status')).toContainText('No email was sent');
  await page.getByRole('link', { name: 'Back to login' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome back' })).toBeVisible();
  await page.getByRole('link', { name: 'Create account' }).click();
  await page.getByLabel('Name', { exact: true }).fill('Demo Person');
  await email.fill('test@example.test');
  await expect(email).toHaveValue('test@example.test');
  await page.getByLabel('Password').fill('synthetic-demo');
  await page.getByRole('button', { name: 'Create demo account' }).click();
  await page.getByRole('button', { name: 'Profile menu' }).click();
  await page.getByRole('menuitem', { name: 'Profile settings' }).click();
  await expect(page.getByLabel('Full name')).toHaveValue('Demo Person');
  await expect(page.getByRole('link', { name: 'Manage Gmail' })).toBeVisible();
  await expect(page.getByText('Not connected', { exact: true })).toBeHidden();
  await page.getByLabel('Full name').fill('Updated Demo');
  await page.getByRole('button', { name: 'Save profile' }).click();
  await expect(page.getByRole('status')).toContainText('Demo profile updated');
  await page.getByRole('radio', { name: 'Dark', exact: true }).press('ArrowLeft');
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  await page.getByText('Dark', { exact: true }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
});

test('manual transaction validation, filters and edit', async ({ page }) => {
  await demo(page);
  await page.getByRole('link', { name: 'Transactions', exact: true }).click();
  await page.getByRole('button', { name: 'Add transaction' }).click();
  await page.getByRole('textbox', { name: 'Description' }).fill('Demo cinema');
  await select(page, 'Account', 'Cash on hand');
  await select(page, 'Category', 'Shopping · Expense');
  const amount = page.getByLabel('Amount (INR)');
  await amount.fill('29.999');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('up to two decimals');
  await amount.fill('299.90');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await page.getByLabel('Search transactions').fill('demo cinema');
  const row = page.getByRole('row').filter({ hasText: 'Demo cinema' });
  await expect(row).toContainText('₹299.90');
  await select(page, 'Source', 'SMS');
  await expect(page.getByText('No matching transactions')).toBeVisible();
  await select(page, 'Source', 'Manual');
  await row.getByRole('button', { name: 'Edit Demo cinema' }).click();
  await amount.fill('349.90');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await row.getByRole('button', { name: 'Details for Demo cinema' }).click();
  await expect(page.getByRole('dialog')).toContainText('₹349.90');
  await page.keyboard.press('Escape');
  await expect(row.getByRole('button', { name: 'Details for Demo cinema' })).toBeFocused();
});
