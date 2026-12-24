import { expect, Page, test } from '@playwright/test';

const widths = [320, 768, 1440];
const publicRoutes = [
  ['/login', 'Welcome back'], ['/register', 'Create an account'], ['/forgot-password', 'Reset password'],
] as const;
const privateRoutes = [
  ['/', 'Financial overview'], ['/dashboard', 'Financial overview'], ['/accounts', 'Accounts'],
  ['/transactions', 'Transactions'], ['/transactions/review', 'Pending transaction review'],
  ['/transactions/review/demo', 'Pending transaction review'], ['/categories', 'Categories'],
  ['/budgets', 'Budgets'], ['/savings-goals', 'Savings goals'], ['/analytics', 'Analytics'],
  ['/recurring', 'Recurring payments'], ['/splits', 'Split expenses'], ['/settings', 'Settings'],
  ['/settings/gmail', 'Connected accounts'], ['/settings/gmail/demo', 'Connected accounts'],
  ['/unknown-route-for-test', 'Financial overview'],
] as const;

async function checkLayouts(page: Page, route: string, title: string, theme: 'dark' | 'light'): Promise<void> {
  await page.goto(route);
  await expect(page.getByRole('heading', { name: title, exact: true, level: 1 })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
  for (const width of widths) {
    await page.setViewportSize({ width, height: 900 });
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth), {
      message: `${route} on ${theme} at ${width}px`,
    }).toBe(width);
  }
}

test('all application routes fit mobile, tablet and desktop in both themes', async ({ page }) => {
  test.setTimeout(120_000);
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  await page.addInitScript(() => {
    const theme = sessionStorage.getItem('route-test-theme');
    if (theme) localStorage.setItem('canopy-theme', theme);
  });
  await page.goto('/login');
  for (const theme of ['dark', 'light'] as const) {
    await page.evaluate(value => sessionStorage.setItem('route-test-theme', value), theme);
    for (const [route, title] of publicRoutes) await checkLayouts(page, route, title, theme);
  }
  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('Route Audit');
  await page.getByLabel('Email', { exact: true }).fill(`routes-${crypto.randomUUID()}@example.com`);
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-route-audit-186');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page).toHaveURL(/\/dashboard$/);
  for (const theme of ['dark', 'light'] as const) {
    await page.evaluate(value => sessionStorage.setItem('route-test-theme', value), theme);
    for (const [route, title] of privateRoutes) await checkLayouts(page, route, title, theme);
  }
  expect(errors).toEqual([]);
});

test('ledger pagination retains the selected filter and resets when it changes', async ({ page, request }) => {
  const api = '/api/v1';
  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('Pagination Audit');
  await page.getByLabel('Email', { exact: true }).fill(`pagination-${crypto.randomUUID()}@example.com`);
  await page.getByLabel('Password', { exact: true }).fill('Synthetic-pagination-241');
  const loginResponse = page.waitForResponse(response => new URL(response.url()).pathname === api + '/auth/browser/login');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  const login = await loginResponse;
  expect(login.ok()).toBe(true);
  const headers = { Authorization: 'Bearer ' + (await login.json()).access_token };
  const account = await request.post(api + '/accounts', {
    headers, data: { name: 'Pagination account', account_type: 'BANK', currency: 'INR', opening_balance: '100.00' },
  });
  expect(account.status()).toBe(201);
  const accountId = (await account.json()).id;
  for (let index = 0; index < 26; index++) {
    expect((await request.post(api + '/transactions', {
      headers: { ...headers, 'Idempotency-Key': crypto.randomUUID() },
      data: {
        account_id: accountId, transaction_type: 'EXPENSE', amount: '1.00', currency: 'INR',
        transaction_date: new Date().toISOString(), description: 'Synthetic ledger entry ' + index,
      },
    })).status()).toBe(201);
  }

  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Transactions', exact: true }).click();
  const type = page.getByRole('combobox', { name: 'Type', exact: true });
  await type.click();
  await page.getByRole('option', { name: 'Expense', exact: true }).click();
  await page.getByRole('button', { name: 'Next', exact: true }).click();
  await expect(page.getByText('Page 2', { exact: true })).toBeVisible();
  await expect(page.locator('tbody tr')).toHaveCount(1);
  await expect(page.getByRole('button', { name: 'Next', exact: true })).toBeDisabled();
  await expect(type).toContainText('Expense');
  await type.press('Enter');
  await expect(page.getByRole('listbox', { name: 'Type', exact: true })).toBeFocused();
  await page.keyboard.press('Home');
  await page.keyboard.press('Enter');
  await expect(type).toContainText('All types');
  await expect(page.getByText('Page 1', { exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Previous', exact: true })).toBeDisabled();
});
