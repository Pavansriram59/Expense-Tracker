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
  await wallet.getByRole('button', { name: 'Actions for Demo wallet' }).click();
  await page.getByRole('menuitem', { name: 'Edit' }).click();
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
  await page.getByRole('button', { name: 'Actions for Matinee ticket' }).click();
  await page.getByRole('menuitem', { name: 'Edit' }).click();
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
  const cinema = page.getByRole('list', { name: 'Exact spending by category' })
    .getByRole('listitem').filter({ hasText: 'Cinema' });
  await expect(cinema).toContainText('₹175.50');
  await expect(page.locator('app-chart:not(.compact) canvas')).toHaveCount(2);
  if (process.env['EVIDENCE_SCREENSHOTS'] === '1') {
    await page.screenshot({ path: '../evidence/phase-05/5b/dashboard-api.png', fullPage: true });
  }

  await page.getByRole('link', { name: 'Transactions', exact: true }).click();
  await page.getByLabel('Search transactions').fill('Matinee');
  await page.getByRole('button', { name: 'Actions for Matinee ticket' }).click();
  await page.getByRole('menuitem', { name: 'Void' }).click();
  await page.getByRole('button', { name: 'Void transaction', exact: true }).click();
  await expect(page.getByText('No matching transactions')).toBeVisible();
  await select(page, 'Status', 'Include voided');
  await expect(page.getByRole('row').filter({ hasText: 'Matinee ticket' })).toContainText('Voided');

  await page.getByRole('link', { name: 'Accounts', exact: true }).click();
  const reserve = page.getByRole('article').filter({ hasText: 'Demo reserve' });
  await reserve.getByRole('button', { name: 'Actions for Demo reserve' }).click();
  await page.getByRole('menuitem', { name: 'Archive' }).click();
  await page.getByRole('alertdialog').getByRole('button', { name: 'Archive' }).click();
  await expect(reserve).toContainText('Archived');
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

test('native-contract replay posts once and Angular shows the same balance', async ({ page, request, baseURL }) => {
  const api = baseURL + '/api/v1';
  const email = 'native-replay-' + crypto.randomUUID() + '@example.com';
  const password = 'Synthetic-preview-456';
  expect((await request.post(api + '/auth/register', {
    data: { email, password, full_name: 'Sync fixture' },
  })).status()).toBe(201);
  const login = await request.post(api + '/auth/login', { data: { email, password } });
  expect(login.ok()).toBe(true);
  const headers = { Authorization: 'Bearer ' + (await login.json()).access_token };
  const accountResponse = await request.post(api + '/accounts', {
    headers, data: { name: 'Sync account', account_type: 'BANK', currency: 'INR', opening_balance: '500.00' },
  });
  expect(accountResponse.status()).toBe(201);
  const accountId = (await accountResponse.json()).id;
  const posting = {
    headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() },
    data: {
      account_id: accountId, transaction_type: 'EXPENSE', amount: '20.01', currency: 'INR',
      transaction_date: new Date().toISOString(), description: 'Synced draft',
    },
  };
  const first = await request.post(api + '/transactions', posting);
  const replay = await request.post(api + '/transactions', posting);
  expect(first.status()).toBe(201);
  expect(replay.status()).toBe(201);
  expect((await replay.json()).id).toBe((await first.json()).id);

  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in', exact: true }).press('Enter');
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();
  await expect(page.getByText('₹479.99', { exact: true }).first()).toBeVisible();
  await page.getByRole('link', { name: 'Transactions', exact: true }).press('Enter');
  await expect(page.getByRole('row').filter({ hasText: 'Synced draft' })).toHaveCount(1);
  await page.getByRole('button', { name: 'Actions for Synced draft' }).press('Enter');
  await page.getByRole('menuitem', { name: 'Void' }).press('Enter');
  const dialog = page.getByRole('alertdialog');
  await expect(dialog).toBeVisible();
  await dialog.getByRole('button', { name: 'Void transaction', exact: true }).press('Enter');
  await expect(dialog).toBeHidden();
  await expect(page.getByRole('row').filter({ hasText: 'Synced draft' })).toHaveCount(0);

  const balance = await request.get(api + '/accounts/' + accountId, { headers });
  expect(balance.ok()).toBe(true);
  expect((await balance.json()).current_balance).toBe('500.00');
});
