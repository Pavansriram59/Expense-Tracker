import { expect, test } from '@playwright/test';

test('budgets, savings and date-range analytics use the live ledger', async ({ page }) => {
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('Synthetic planning user');
  await page.getByLabel('Email').fill('planning-' + crypto.randomUUID() + '@example.com');
  await page.getByLabel('Password').fill('Synthetic-test-123');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();

  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  await page.getByRole('button', { name: 'Add account' }).click();
  await page.getByRole('dialog').getByLabel('Name', { exact: true }).fill('Synthetic bank');
  await page.getByLabel('Opening balance (INR)').fill('500');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Synthetic bank' })).toBeVisible();

  await page.getByRole('link', { name: 'Transactions', exact: true }).click();
  await page.getByRole('button', { name: 'Add transaction' }).click();
  await page.getByLabel('Description').fill('Test lunch');
  await page.getByLabel('Date (UTC)').fill('2026-06-10');
  await page.getByRole('dialog').getByLabel('Amount', { exact: true }).fill('85');
  await page.getByRole('combobox', { name: 'Account', exact: true }).click();
  await page.getByRole('option', { name: 'Synthetic bank', exact: true }).click();
  await page.getByRole('combobox', { name: 'Category', exact: true }).click();
  await page.getByRole('option', { name: /Food & dining/ }).click();
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Test lunch' })).toBeVisible();

  await page.getByRole('link', { name: 'Budgets', exact: true }).click();
  await page.getByRole('button', { name: 'Create budget' }).click();
  await page.getByRole('combobox', { name: 'Category', exact: true }).click();
  await page.getByRole('option', { name: 'Food & dining', exact: true }).click();
  await page.getByRole('dialog').getByLabel('Month', { exact: true }).fill('2026-06');
  await page.getByLabel('Limit (INR)').fill('100');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  const budget = page.getByRole('article').filter({ hasText: 'Food & dining' });
  await expect(budget).toContainText('85.00% used');
  await expect(budget).toContainText('Threshold reached');
  await budget.getByRole('button', { name: 'Edit', exact: true }).click();
  await page.getByLabel('Limit (INR)').fill('80');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(budget.getByText('Over budget', { exact: true })).toBeVisible();

  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Savings goals', exact: true }).click();
  await page.getByRole('button', { name: 'Create savings goal', exact: true }).click();
  await page.getByLabel('Goal name').fill('Emergency fund');
  await page.getByLabel('Target (INR)').fill('1000');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  const goal = page.getByRole('article').filter({ hasText: 'Emergency fund' });
  await goal.getByRole('button', { name: 'Contribute', exact: true }).click();
  await page.getByLabel('Amount (INR)').fill('250.50');
  await page.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(goal).toContainText('25.05% saved');
  await goal.getByRole('button', { name: 'History', exact: true }).click();
  await expect(goal.getByRole('list', { name: 'Contribution history' })).toContainText('250.50');

  await page.getByRole('link', { name: 'Overview', exact: true }).click();
  await page.getByRole('link', { name: 'Explore analytics', exact: true }).click();
  await page.getByLabel('From (UTC)').fill('2026-06-01');
  await page.getByLabel('Through (UTC)').fill('2026-07-01');
  await page.getByRole('button', { name: 'Apply dates', exact: true }).click();
  await expect(page.getByText(/2026-06-01 through 2026-07-01/)).toBeVisible();
  await page.getByRole('button', { name: 'All category totals' }).click();
  await expect(page.getByText('Food & dining', { exact: true })).toBeVisible();
  await expect(page.getByText(/2026-06 · Food & dining/)).toBeVisible();
  await expect(page.getByText('Emergency fund', { exact: true })).toBeVisible();
  await expect(page.locator('canvas')).toHaveCount(3);
  await page.getByRole('link', { name: 'Manage budgets', exact: true }).click();
  await page.getByLabel('Budget month (UTC)').fill('2026-06');
  await page.getByLabel('Budget month (UTC)').dispatchEvent('change');
  await budget.getByRole('button', { name: 'Delete', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Delete', exact: true }).click();
  await expect(page.getByText('No budgets for this month')).toBeVisible();
});
