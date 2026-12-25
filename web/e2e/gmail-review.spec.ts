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
  await expect(gmail.getByRole('cell').first()).toContainText('Possible duplicate');
  expect((await gmail.boundingBox())?.height).toBeLessThanOrEqual(64);
  await expect(sms.getByRole('cell').first()).toContainText('Possible duplicate');
  await expect(incorrect.getByRole('cell').first()).toContainText('Needs attention');
  await expect(market.getByRole('cell').first().locator('[hlmBadge]')).toHaveCount(0);
  if (process.env['EVIDENCE_GMAIL'] === '1') {
    await page.screenshot({ path: '../evidence/phase-05/5c/pending-review-demo.png', fullPage: true });
  }

  const moreMarket = market.getByRole('button', { name: /More actions for Corner Market/ });
  const menu = page.getByRole('menu');
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'false');
  await expect(menu).toBeHidden();
  await moreMarket.press('Enter');
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'true');
  await expect(menu.getByRole('menuitem', { name: 'Edit' })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(menu).toBeHidden();
  await expect(moreMarket).toBeFocused();
  await moreMarket.click();
  await moreMarket.click();
  await expect(menu).toBeHidden();
  await moreMarket.click();
  await page.getByRole('heading', { name: 'Pending review' }).click();
  await expect(menu).toBeHidden();
  await moreMarket.click();
  await menu.getByRole('menuitem', { name: 'Edit' }).click();
  await expect(menu).toBeHidden();
  const longName = 'Corner Market corrected — a deliberately long synthetic merchant description';
  await page.getByLabel('Merchant or description').fill(longName);
  await page.getByRole('button', { name: 'Save corrections' }).click();
  await expect(moreMarket).toBeFocused();
  await expect(moreMarket).toHaveAttribute('aria-expanded', 'false');
  const table = page.getByRole('table', { name: 'Pending transactions' });
  await expect(table).toHaveAttribute('data-slot', 'table');
  await expect(table.getByRole('columnheader', { name: 'Amount' })).toHaveCSS('position', 'sticky');
  await expect(table.getByRole('columnheader', { name: 'Amount' })).toHaveCSS('text-align', 'end');
  await expect(table.getByRole('columnheader')).toHaveText(['Payment', 'Account', 'Source', 'Amount', 'Actions']);
  await expect(market).not.toContainText('96%');
  await expect(market.locator('[hlmBadge]').filter({ hasText: 'Gmail' })).toBeVisible();
  const merchant = market.getByText(longName, { exact: true });
  await expect(merchant).toHaveAttribute('tabindex', '0');
  await merchant.focus();
  const details = page.getByRole('tooltip').filter({ hasText: longName });
  await expect(details).toBeVisible();
  await expect(details).toContainText('Parse confidence 96%');
  await page.keyboard.press('Escape');
  await expect(details).toBeHidden();

  await page.setViewportSize({ width: 320, height: 800 });
  await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
  await expect(table).toBeVisible();
  await expect(market.getByText('₹250')).toBeVisible();
  await expect(market.getByRole('button', { name: 'Confirm ' + longName })).toBeInViewport();
  await expect(incorrect.getByRole('cell').first()).toContainText('Needs attention');
  await page.getByRole('button', { name: /Switch to light theme/ }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  await moreMarket.click();
  await expect(menu).toBeInViewport({ ratio: 1 });
  await menu.getByRole('menuitem', { name: 'Confirm shared expense' }).click();
  await page.getByRole('button', { name: 'Confirm transaction', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Split expense · Phase 6 preview' })).toBeVisible();
  await page.getByRole('button', { name: 'Close', exact: true }).click();
  await expect(market).toHaveCount(0);

  const incorrectActions = incorrect.getByRole('button', { name: /More actions/ });
  await incorrectActions.click();
  await menu.getByRole('menuitem', { name: 'Reject' }).click();
  const rejection = page.getByRole('alertdialog', { name: 'Reject Non-payment alert' });
  await expect(rejection).toHaveAccessibleDescription(/without changing balances/);
  await expect(rejection.getByRole('button', { name: 'Cancel' })).toBeFocused();
  await rejection.getByRole('button', { name: 'Cancel' }).click();
  await expect(incorrectActions).toBeFocused();
  await expect(incorrect).toBeVisible();
  await incorrectActions.click();
  await menu.getByRole('menuitem', { name: 'Reject' }).click();
  await rejection.getByRole('button', { name: 'Reject transaction' }).click();
  await expect(incorrect).toHaveCount(0);
  await gmail.getByRole('button', { name: 'Confirm Indigo Books' }).click();
  await page.getByRole('button', { name: 'Confirm transaction', exact: true }).click();
  await expect(gmail).toHaveCount(0);
  await sms.getByRole('button', { name: /More actions/ }).click();
  await menu.getByRole('menuitem', { name: 'Find match' }).click();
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
