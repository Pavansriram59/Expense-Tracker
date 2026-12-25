import { expect, test } from '@playwright/test';

test('accounts load, create, edit, and archive with synthetic API responses', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  const token = 'fixture.' + Buffer.from(JSON.stringify({ sub: 'fixture', sid: 'accounts' })).toString('base64url') + '.fixture';
  const opening = { id: 'fixture-account', name: 'Fixture savings', account_type: 'BANK', currency: 'INR',
    opening_balance: '125.50', current_balance: '125.50', account_number_suffix: '9842' as string | null,
    archived_at: null as string | null, created_at: '2026-12-14T00:00:00Z', updated_at: '2026-12-14T00:00:00Z' };
  let account: typeof opening | null = null;
  let archiveCalls = 0;
  let releaseAccounts!: () => void;
  const gate = new Promise<void>(resolve => { releaseAccounts = resolve; });
  await page.route('**/api/v1/**', async route => {
    const request = route.request();
    const path = new URL(request.url()).pathname;
    if (path === '/api/v1/auth/browser/refresh') {
      return route.fulfill({ json: { access_token: token, expires_in: 900, token_type: 'bearer' } });
    }
    if (path === '/api/v1/users/me') {
      return route.fulfill({ json: { id: 'fixture', full_name: 'Accounts Fixture', email: 'accounts@example.test', base_currency: 'INR' } });
    }
    if (path === '/api/v1/accounts' && request.method() === 'GET') {
      await gate;
      return route.fulfill({ json: account ? [account] : [] });
    }
    if (path === '/api/v1/accounts' && request.method() === 'POST') {
      expect(request.postDataJSON()).toEqual({
        name: opening.name, account_type: opening.account_type, currency: 'INR',
        opening_balance: '125.50', account_number_suffix: '9842',
      });
      account = { ...opening };
      return route.fulfill({ status: 201, json: account });
    }
    if (path === '/api/v1/accounts/fixture-account' && account) {
      if (request.method() === 'PATCH') {
        expect(request.postDataJSON()).toEqual({ name: 'Renamed savings', account_number_suffix: null });
        account = { ...account, name: 'Renamed savings', account_number_suffix: null,
          updated_at: '2026-12-15T00:00:00Z' };
      } else {
        expect(request.method()).toBe('GET');
      }
      return route.fulfill({ json: account });
    }
    if (path === '/api/v1/accounts/fixture-account/archive' && account) {
      expect(request.method()).toBe('POST');
      archiveCalls++;
      account = { ...account, archived_at: '2026-12-16T00:00:00Z', updated_at: '2026-12-16T00:00:00Z' };
      return route.fulfill({ json: account });
    }
    throw new Error('Unexpected fixture request: ' + path);
  });

  await page.goto('/accounts');
  try {
    await expect(page.getByRole('status')).toContainText('Loading accounts');
    await expect(page.locator('[hlmSkeleton]')).toHaveCount(15);
    await expect(page.getByText('No accounts yet')).toBeHidden();
  } finally {
    releaseAccounts();
  }
  await page.getByRole('button', { name: 'Add your first account' }).click();
  const form = page.getByRole('dialog', { name: 'Add account' });
  await form.getByLabel('Name', { exact: true }).fill(opening.name);
  await form.getByLabel('Opening balance (INR)').fill(opening.opening_balance);
  await form.getByLabel('Account suffix (last four digits)').fill('9842');
  await form.getByRole('button', { name: 'Save' }).click();
  const savings = page.getByRole('article', { name: opening.name });
  await expect(savings).toContainText('•••• 9842');
  await expect(savings).toContainText('₹125.50');
  expect((await savings.boundingBox())?.width).toBeLessThan(400);
  await savings.getByRole('button').click();
  await page.getByRole('menuitem', { name: 'View details' }).click();
  const details = page.getByRole('dialog', { name: opening.name });
  await expect(details).toContainText('Current balance');
  await details.getByRole('button', { name: 'Close' }).click();
  await savings.getByRole('button').click();
  await page.getByRole('menuitem', { name: 'Edit' }).click();
  const edit = page.getByRole('dialog', { name: 'Edit account' });
  await edit.getByLabel('Name', { exact: true }).fill('Renamed savings');
  await edit.getByLabel('Account suffix (last four digits)').clear();
  await edit.getByRole('button', { name: 'Save' }).click();

  const renamed = page.getByRole('article', { name: 'Renamed savings' });
  await expect(renamed).not.toContainText('9842');
  const actions = renamed.getByRole('button');
  await actions.click();
  await page.getByRole('menuitem', { name: 'Archive' }).click();
  const confirmation = page.getByRole('alertdialog', { name: 'Archive Renamed savings' });
  await expect(confirmation.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await confirmation.getByRole('button', { name: 'Cancel' }).click();
  await expect(actions).toBeFocused();
  expect(archiveCalls).toBe(0);
  await actions.click();
  await page.getByRole('menuitem', { name: 'Archive' }).click();
  await confirmation.getByRole('button', { name: 'Archive', exact: true }).click();
  await expect(renamed).toContainText('Archived');
  await expect(renamed).toContainText('₹125.50');
  await expect(page.getByRole('region', { name: 'Active account balances' })).toBeHidden();
  expect(archiveCalls).toBe(1);
  await actions.click();
  await expect(page.getByRole('menuitem')).toHaveText(['View details']);
});
