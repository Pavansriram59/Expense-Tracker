import { expect, test } from '@playwright/test';

test.use({ timezoneId: 'America/Los_Angeles' });

test('ledger preserves paging, UTC dates, and void safeguards against synthetic API responses', async ({ page }) => {
  const token = 'fixture.' + Buffer.from(JSON.stringify({ sub: 'fixture', sid: 'ledger' })).toString('base64url') + '.fixture';
  const account = { id: 'primary', name: 'Fixture bank', account_type: 'BANK', currency: 'INR',
    opening_balance: '0.00', current_balance: '0.00', archived_at: null, account_number_suffix: null };
  const payment = { id: 'expense', version: 1, transaction_type: 'EXPENSE', account_id: account.id,
    to_account_id: null, amount: '150.00', currency: 'INR', transaction_date: '2026-12-14T00:05:00Z',
    category: 'Travel', description: 'Fixture expense', status: 'CONFIRMED', sources: [{ source: 'MANUAL' }] };
  const income = { ...payment, id: 'income', transaction_type: 'INCOME', description: 'Fixture income' };
  const transfer = { ...payment, id: 'transfer', transaction_type: 'TRANSFER', to_account_id: 'reserve',
    description: 'Fixture transfer', category: null };
  const older = { ...payment, id: 'older', description: 'Older expense' };
  let voidCalls = 0;
  const queries: URLSearchParams[] = [];
  let releaseFirstPage!: () => void;
  const firstPage = new Promise<void>(resolve => { releaseFirstPage = resolve; });
  await page.route('**/api/v1/**', async route => {
    const url = new URL(route.request().url());
    switch (url.pathname) {
      case '/api/v1/auth/browser/refresh':
        return route.fulfill({ json: { access_token: token, expires_in: 900, token_type: 'bearer' } });
      case '/api/v1/users/me':
        return route.fulfill({ json: { id: 'fixture', full_name: 'Ledger Fixture', email: 'ledger@example.test', base_currency: 'INR' } });
      case '/api/v1/accounts':
        return route.fulfill({ json: [account, { ...account, id: 'reserve', name: 'Fixture reserve' }] });
      case '/api/v1/categories':
        return route.fulfill({ json: [] });
      case '/api/v1/transactions':
        if (!queries.length) await firstPage;
        return route.fulfill({ json: readPage(url.searchParams) });
      case '/api/v1/transaction-candidates':
        return route.fulfill({ json: { items: [], page: 1, limit: 25, has_more: false } });
      case '/api/v1/transactions/expense':
        expect(route.request().method()).toBe('DELETE');
        voidCalls++;
        return route.fulfill({ json: { ...payment, status: 'VOIDED' } });
      default:
        throw new Error('Unexpected fixture request: ' + url.pathname);
    }
  });

  function readPage(params: URLSearchParams) {
    queries.push(params);
    const currentPage = Number(params.get('page'));
    const items = currentPage === 2 ? [older] : [payment, income, transfer];
    return { page: currentPage, limit: 25, has_more: currentPage === 1, items: items
      .filter(item => (!params.has('type') || params.get('type') === item.transaction_type) &&
        (item !== payment || !voidCalls || params.get('include_voided') === 'true'))
      .map(item => item === payment && voidCalls ? { ...item, status: 'VOIDED' } : item) };
  }

  await page.goto('/transactions');
  try {
    await expect(page.getByRole('region', { name: 'Transaction history' }).getByText('Loading…')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled();
  } finally {
    releaseFirstPage();
  }
  const table = page.getByRole('table', { name: 'Transactions' });
  const expense = table.getByRole('row').filter({ hasText: 'Fixture expense' });
  await expect(expense.locator('time')).toHaveText('14 Dec 2026');
  await expect(expense.locator('time')).toHaveAttribute('datetime', '2026-12-14');
  await expect(expense.getByRole('cell').filter({ hasText: '₹150' })).toHaveCSS('text-align', 'end');
  await expect(table.getByRole('row').filter({ hasText: 'Fixture income' })).toContainText('+₹150');
  await expect(table.getByRole('row').filter({ hasText: 'Fixture transfer' })).toContainText('Fixture reserve');
  const type = page.getByRole('combobox', { name: 'Type' });
  await type.click();
  await page.getByRole('option', { name: 'Expense' }).click();
  await page.getByRole('button', { name: 'Next' }).click();
  await expect(table.getByRole('row').filter({ hasText: 'Older expense' })).toBeVisible();
  expect(queries.at(-1)?.get('type')).toBe('EXPENSE');
  await expect(page.getByRole('button', { name: 'Next' })).toBeDisabled();
  await page.getByRole('button', { name: 'Clear filters' }).click();
  await expect(expense).toBeVisible();
  expect(queries.at(-1)?.get('page')).toBe('1');
  expect(queries.at(-1)?.has('type')).toBe(false);

  const actions = expense.getByRole('button', { name: 'Actions for Fixture expense' });
  const alert = page.getByRole('alertdialog', { name: 'Void Fixture expense' });
  await actions.click();
  await page.getByRole('menuitem', { name: 'Void' }).click();
  await expect(alert.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await alert.getByRole('button', { name: 'Cancel' }).click();
  await expect(actions).toBeFocused();
  expect(voidCalls).toBe(0);
  await actions.click();
  await page.getByRole('menuitem', { name: 'Void' }).click();
  await alert.getByRole('button', { name: 'Void transaction' }).click();
  await expect(expense).toBeHidden();
  expect(voidCalls).toBe(1);
  await page.getByRole('combobox', { name: 'Status' }).click();
  await page.getByRole('option', { name: 'Include voided' }).click();
  await expect(expense).toContainText('Voided');
  await actions.click();
  await expect(page.getByRole('menu', { name: 'Actions for Fixture expense' }).getByRole('menuitem')).toHaveText(['Details']);
  await page.keyboard.press('Escape');
  await page.getByRole('link', { name: 'Review imports' }).click();
  const backToTransactions = page.getByRole('link', { name: 'Back to transactions' });
  await expect(backToTransactions).toHaveAttribute('href', '/transactions');
  await backToTransactions.click();
  await expect(table).toBeVisible();
});
