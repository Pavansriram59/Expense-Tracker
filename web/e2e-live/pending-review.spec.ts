import { expect, test } from '@playwright/test';

test('browser decisions persist in the backend used by another client', async ({ page, request, baseURL }) => {
  const api = baseURL + '/api/v1';
  const email = 'review-' + crypto.randomUUID() + '@example.com';
  const password = 'Synthetic-review-521';
  expect((await request.post(api + '/auth/register', {
    data: { email, password, full_name: 'Review Fixture' },
  })).status()).toBe(201);
  const login = await request.post(api + '/auth/login', { data: { email, password } });
  expect(login.ok()).toBe(true);
  const token = (await login.json()).access_token;
  const headers = { Authorization: 'Bearer ' + token };
  const account = await request.post(api + '/accounts', {
    headers, data: { name: 'Review savings', account_type: 'BANK', currency: 'INR', opening_balance: '5000.00' },
  });
  expect(account.status()).toBe(201);
  const accountId = (await account.json()).id;

  for (const row of [
    { source: 'GMAIL', merchant: 'Synthetic email', amount: '250.00' },
    { source: 'SMS', merchant: 'Incorrect SMS alert', amount: '1200.00' },
  ]) {
    const staged = await request.post(api + '/transaction-candidates', {
      headers,
      data: {
        source: row.source, namespace: 'browser-test', message_id: crypto.randomUUID(), confidence: '0.82',
        facts: {
          amount: row.amount, currency: 'INR', direction: 'debit', timestamp: '2026-12-14T07:05:00Z',
          merchant: row.merchant, account_reference: '0421',
        },
      },
    });
    expect(staged.status()).toBe(201);
  }

  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await page.getByRole('link', { name: '2 pending', exact: true }).click();
  const gmail = page.getByRole('row').filter({ hasText: 'Synthetic email' });
  await expect(gmail.getByRole('cell').first()).toContainText('Missing details');
  await gmail.getByText('Synthetic email', { exact: true }).focus();
  await expect(page.getByRole('tooltip')).toContainText('Parse confidence 82%');
  await page.keyboard.press('Escape');
  await expect(gmail).toContainText('0421');
  await gmail.getByRole('button', { name: /More actions for Synthetic email/ }).click();
  await page.getByRole('menuitem', { name: 'Edit' }).click();
  await page.getByRole('combobox', { name: 'Account', exact: true }).click();
  await page.getByRole('option', { name: 'Review savings', exact: true }).click();
  await page.getByRole('button', { name: 'Save corrections' }).click();
  await expect(gmail).toContainText('Review savings');
  await expect(gmail.getByRole('cell').first()).not.toContainText('Missing details');
  expect((await (await request.get(api + '/accounts/' + accountId, { headers })).json()).current_balance).toBe('5000.00');

  await gmail.getByRole('button', { name: 'Confirm Synthetic email' }).click();
  await page.getByRole('button', { name: 'Confirm transaction', exact: true }).click();
  await expect(gmail).toHaveCount(0);
  await page.getByRole('button', { name: /More actions for Incorrect SMS alert/ }).click();
  await page.getByRole('menuitem', { name: 'Reject' }).click();
  await page.getByRole('alertdialog', { name: 'Reject Incorrect SMS alert' })
    .getByRole('button', { name: 'Reject transaction', exact: true }).click();
  await expect(page.getByText('No pending transactions')).toBeVisible();

  const posted = await (await request.get(api + '/transactions?source=GMAIL', { headers })).json();
  expect(posted.items).toHaveLength(1);
  expect(posted.items[0]).toEqual(expect.objectContaining({ amount: '250.00', account_id: accountId }));
  const confirmed = await (await request.get(api + '/transaction-candidates?status=CONFIRMED', { headers })).json();
  expect(confirmed.items).toHaveLength(1);
  const conflict = await request.post(api + '/transaction-candidates/' + confirmed.items[0].id + '/decisions', {
    headers, data: { version: 1, action: 'CONFIRM' },
  });
  expect(conflict.status()).toBe(409);
  expect((await (await request.get(api + '/accounts/' + accountId, { headers })).json()).current_balance).toBe('4750.00');
});
