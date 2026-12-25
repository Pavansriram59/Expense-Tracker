import { expect, test } from '@playwright/test';

test('synthetic Gmail import, unified review, and duplicate linking', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  let gmailRequests = 0;
  page.on('request', request => {
    if (request.url().includes('/email-connections/') || request.url().includes('accounts.google.com')) gmailRequests++;
  });
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  await page.getByRole('link', { name: 'Settings', exact: true }).click();
  await page.getByRole('link', { name: 'Manage Gmail' }).click();
  await expect(page.getByRole('heading', { name: 'Connected accounts' })).toBeVisible();
  await expect(page.getByText('No imports yet')).toBeVisible();
  await page.getByRole('button', { name: 'Connect synthetic Gmail' }).click();
  await expect(page.getByText('canopy-demo@example.test')).toBeVisible();
  await page.getByRole('button', { name: 'Import now' }).click();
  await expect(page.getByRole('row').filter({ hasText: 'Complete' })).toContainText('3');
  if (process.env['EVIDENCE_GMAIL'] === '1') {
    await page.screenshot({ path: '../evidence/phase-05/5c/gmail-demo.png', fullPage: true });
  }
  await page.getByRole('button', { name: 'Import now' }).click();
  await expect(page.getByRole('row').filter({ hasText: 'No new transactions' })).toContainText('0');
  await page.getByRole('button', { name: 'Simulate import failure' }).click();
  await expect(page.getByRole('alert')).toContainText('Synthetic provider unavailable');

  await page.getByRole('link', { name: 'Review pending transactions' }).click();
  const market = page.getByRole('row').filter({ hasText: 'Corner Market' });
  const gmail = page.getByRole('row').filter({ hasText: 'Indigo Books' }).filter({ hasText: 'Gmail' });
  const sms = page.getByRole('row').filter({ hasText: 'Indigo Books' }).filter({ hasText: 'SMS' });
  const incorrect = page.getByRole('row').filter({ hasText: 'Non-payment alert' });
  await expect(market).toContainText('₹250');
  await expect(gmail).toContainText('₹1,200');
  await expect(gmail).toContainText('Possible duplicate');
  await expect(sms).toContainText('Possible duplicate');
  await expect(incorrect).toContainText('Needs attention');
  if (process.env['EVIDENCE_GMAIL'] === '1') {
    await page.screenshot({ path: '../evidence/phase-05/5c/pending-review-demo.png', fullPage: true });
  }

  const moreMarket = market.getByRole('button', { name: /More actions for Corner Market/ });
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'false');
  await expect(market.getByRole('button', { name: 'Edit Corner Market' })).toBeHidden();
  await moreMarket.press('Enter');
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'true');
  await market.getByRole('button', { name: 'Edit Corner Market' }).click();
  await page.getByLabel('Merchant or description').fill('Corner Market corrected');
  await page.getByRole('button', { name: 'Save corrections' }).click();
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'true');
  await market.getByRole('button', { name: 'Confirm shared expense Corner Market corrected' }).click();
  await page.getByRole('button', { name: 'Confirm transaction', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Split expense · Phase 6 preview' })).toBeVisible();
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(market).toHaveCount(0);

  await incorrect.getByRole('button', { name: /More actions/ }).click();
  await incorrect.getByRole('button', { name: 'Reject Non-payment alert' }).click();
  await page.getByRole('button', { name: 'Reject transaction', exact: true }).click();
  await expect(incorrect).toHaveCount(0);
  await gmail.getByRole('button', { name: 'Confirm Indigo Books' }).click();
  await page.getByRole('button', { name: 'Confirm transaction', exact: true }).click();
  await expect(gmail).toHaveCount(0);
  await sms.getByRole('button', { name: /More actions/ }).click();
  await sms.getByRole('button', { name: 'Find match for Indigo Books' }).click();
  await page.getByRole('combobox', { name: 'Confirmed transaction' }).click();
  await page.getByRole('option', { name: /Indigo Books.*1,200/ }).click();
  await page.getByRole('button', { name: 'Link without posting' }).click();
  await expect(page.getByText('No pending transactions')).toBeVisible();

  await page.getByRole('link', { name: 'Back to demo imports' }).click();
  await page.getByRole('button', { name: 'Disconnect Gmail' }).click();
  await expect(page.getByText('Not connected', { exact: true })).toBeVisible();
  await expect(page.getByRole('dialog')).toHaveCount(0);
  await expect(page.getByRole('row').filter({ hasText: 'Complete' })).toContainText('3');
  expect(gmailRequests).toBe(0);
});
