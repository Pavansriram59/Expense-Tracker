import { expect, test } from '@playwright/test';

test('allocate and settle a posted expense without counting the receipt as income', async ({ page, request }) => {
  const email = 'split-' + crypto.randomUUID() + '@example.com';
  const password = 'Synthetic-split-demo-123';
  const api = '/api/v1';
  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('Split Demo');
  await page.getByLabel('Email', { exact: true }).fill(email);
  await page.getByLabel('Password', { exact: true }).fill(password);
  // Seed the ledger with the browser session's token instead of performing a second login.
  const loginResponse = page.waitForResponse(response => new URL(response.url()).pathname === api + '/auth/browser/login');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  const login = await loginResponse;
  expect(login.ok()).toBeTruthy();
  const headers = { Authorization: 'Bearer ' + (await login.json()).access_token };
  const bank = await request.post(api + '/accounts', {
    headers, data: { name: 'Split demo bank', account_type: 'BANK', opening_balance: '100', currency: 'INR' },
  });
  expect(bank.status()).toBe(201);
  const posted = await request.post(api + '/transactions', {
    headers: { ...headers, 'Idempotency-Key': 'shared-lunch' },
    data: { transaction_type: 'EXPENSE', account_id: (await bank.json()).id, amount: '20.01',
      currency: 'INR', transaction_date: new Date().toISOString(), description: 'Shared lunch', category: 'Food' },
  });
  expect(posted.status()).toBe(201);

  await page.getByRole('link', { name: 'Split expenses' }).click();
  await page.getByRole('button', { name: 'Add friend' }).click();
  const dialog = page.getByRole('dialog');
  await dialog.getByLabel('Name', { exact: true }).fill('Taylor');
  await dialog.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(page.getByText('Taylor', { exact: true })).toBeVisible();

  await page.getByRole('button', { name: 'New split' }).click();
  await page.getByRole('combobox', { name: 'Posted expense' }).click();
  await page.getByRole('option', { name: /Shared lunch/ }).click();
  await page.getByRole('checkbox', { name: 'Taylor' }).check();
  await page.getByRole('button', { name: 'Save split' }).click();
  const bill = page.getByRole('article').filter({ hasText: 'Shared lunch' });
  await expect(bill.getByText('Your share: ₹10.01')).toBeVisible();
  await bill.getByRole('button', { name: 'Record partial' }).click();
  await dialog.getByLabel('Amount (INR)').fill('3.00');
  await dialog.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(bill.getByText('Taylor · ₹7 due')).toBeVisible();
  await bill.getByRole('button', { name: 'Settle in full' }).click();
  await dialog.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(bill.getByText('Settled', { exact: true })).toBeVisible();

  await page.getByRole('link', { name: 'Overview' }).click();
  await expect(page.locator('section').filter({ has: page.getByText('Monthly expenses', { exact: true }) })).toContainText('₹10.01');
  await expect(page.locator('section').filter({ has: page.getByText('Posted monthly income', { exact: true }) })).toContainText('₹0');
  await expect(page.locator('section').filter({ has: page.getByText('Total balance', { exact: true }) })).toContainText('₹89.99');
});
