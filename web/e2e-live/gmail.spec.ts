import { expect, test } from '@playwright/test';

test('mocked Gmail OAuth and historical import retain the batch and remove callback proof', async ({ page }) => {
  const flow = crypto.randomUUID();
  const proof = 'r'.repeat(43);
  let state = 'disconnected';
  let completed = 0;
  let slices = 0;
  let incrementalSlices = 0;
  let batchId = '';
  const date_from = '2026-12-01';
  const date_to = '2026-12-10';
  const progress = () => ({
    batch_id: batchId, date_from, date_to,
    status: slices === 1 ? 'running' : 'completed',
    mode: 'historical', stage: 'historical', pages_processed: slices,
    staged: slices, duplicates: 0, skipped: 0, failed: 0,
    updated_at: '2026-12-14T12:00:00Z', retry_at: null, error_code: null,
  });
  const incremental = () => ({
    ...progress(), batch_id: flow, mode: 'incremental',
    status: incrementalSlices === 1 ? 'retry_wait' : 'completed',
    stage: incrementalSlices === 1 ? 'recovery' : 'history',
    coverage_gap: true, retry_at: incrementalSlices === 1 ? '2026-12-14T11:59:00Z' : null,
  });
  const endpoint = '**/api/v1/email-connections/gmail/';
  await page.route(endpoint + 'status', route => route.fulfill({ json: {
    provider: 'gmail', status: state, scopes: [],
    last_successful_sync_at: slices > 1 ? '2026-12-14T12:00:00Z' : null,
  } }));
  await page.route(endpoint + 'authorize', async route => {
    expect(route.request().postDataJSON()).toEqual({ platform: 'angular' });
    await route.fulfill({ json: {
      flow_id: flow, expires_at: new Date(Date.now() + 60_000).toISOString(),
      authorization_url: 'https://accounts.google.com/o/oauth2/v2/auth?state=synthetic',
    } });
  });
  await page.route(/^https:\/\/accounts\.google\.com\/o\/oauth2\/v2\/auth\?/, route => route.fulfill({
    status: 303,
    headers: { Location: new URL('/settings/gmail', page.url()).href + '#flow_id=' + flow + '&status=authorized&result=' + proof },
  }));
  await page.route(endpoint + 'complete', async route => {
    expect(route.request().postDataJSON()).toEqual({ flow_id: flow, result: proof });
    expect(page.url()).not.toContain('#');
    state = 'connected';
    completed++;
    await route.fulfill({ json: { provider: 'gmail', status: state, scopes: [] } });
  });
  await page.route(endpoint + 'sync', async route => {
    if (route.request().method() === 'GET') {
      await route.fulfill({ json: incrementalSlices ? [incremental(), progress()] : slices ? [progress()] : [] });
      return;
    }
    const request = route.request().postDataJSON();
    if (request.mode === 'incremental' || incrementalSlices) {
      if (incrementalSlices) expect(request).toEqual({ batch_id: flow });
      else expect(Object.keys(request).sort()).toEqual(['batch_id', 'mode']);
      incrementalSlices++;
      await route.fulfill({ json: incremental() });
      return;
    }
    if (!slices) batchId = request.batch_id;
    expect(request).toEqual(slices ? { batch_id: batchId } : { batch_id: batchId, date_from, date_to });
    slices++;
    await route.fulfill({ json: progress() });
  });
  await page.route(endpoint + 'disconnect', async route => {
    state = 'disconnected';
    await route.fulfill({ status: 204 });
  });

  await page.goto('/register');
  await page.getByLabel('Name', { exact: true }).fill('OAuth Fixture');
  await page.getByLabel('Email').fill('oauth-' + crypto.randomUUID() + '@example.com');
  await page.getByLabel('Password').fill('Synthetic-fixture-521');
  await page.getByRole('button', { name: 'Create account', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Financial overview' })).toBeVisible();
  await page.goto('/settings/gmail');
  await expect(page.getByText('Not connected', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Connect Gmail', exact: true }).click();
  await expect(page.getByText('Gmail connected.', { exact: true })).toBeVisible();
  expect(completed).toBe(1);
  await expect(page).toHaveURL(/\/settings\/gmail$/);
  expect(await page.evaluate(() => sessionStorage.getItem('canopy-gmail-flow'))).toBeNull();
  const importDates = page.getByRole('button', { name: 'Import dates' });
  await expect(importDates).toHaveAttribute('aria-expanded', 'false');
  await importDates.press('Enter');
  await page.getByLabel('From (UTC)').fill(date_from);
  await page.getByLabel('Until (exclusive UTC)').fill(date_to);
  await importDates.click();
  await expect(page.getByLabel('From (UTC)')).toBeHidden();
  await expect(page.getByText(date_from + ' to before ' + date_to + ' (UTC)')).toBeVisible();
  await page.getByRole('button', { name: 'Import now' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'In progress' }).filter({ hasText: '1 new observations' })).toBeVisible();
  await expect(page.getByText('Import complete. Review the pending transactions.')).toBeVisible();
  expect(slices).toBe(2);
  await page.getByRole('button', { name: 'Sync new messages' }).click();
  await expect(page.getByText('Gmail history expired. The recovery scan covers only seven days.', { exact: false })).toBeVisible();
  await page.screenshot({ path: test.info().outputPath('gmail-recovery.png') });
  await page.getByRole('button', { name: 'Resume import' }).click();
  await expect(page.getByText('Import complete. Review the pending transactions.')).toBeVisible();
  expect(incrementalSlices).toBe(2);
  await page.getByRole('button', { name: 'Disconnect Gmail' }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Disconnect', exact: true }).click();
  await expect(page.getByText('Not connected', { exact: true })).toBeVisible();
});
