import { expect, test } from '@playwright/test';

const evidencePath = '../evidence/phase-02/ui-ux/dark-refresh';

test('finance shell preserves theme, keyboard navigation and readable mobile layouts', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 960 });
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  const nav = page.getByRole('navigation', { name: 'Main navigation' });
  await expect(page.getByRole('button', { name: 'Collapse sidebar' })).toBeVisible();
  await expect(nav.getByRole('link', { name: 'Accounts' }).locator('svg')).toBeVisible();
  await expect(page.locator('app-chart:not(.compact) canvas')).toHaveCount(2);
  await expect(page.locator('app-chart.compact canvas')).toHaveCount(2);
  await expect(page.getByRole('region', { name: 'Budget progress' }).getByRole('progressbar').first()).toBeVisible();
  await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(1, 1, 2)');
  await expect(page.getByRole('region', { name: 'Income vs. expenses' })).toHaveCSS('background-color', 'rgb(16, 17, 21)');
  if (process.env['UI_PHASE_2_CAPTURE']) {
    await page.screenshot({ path: evidencePath + '/desktop-dark.png', animations: 'disabled' });
  }
  await page.getByRole('button', { name: 'Switch to light theme' }).click();
  await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(244, 245, 248)');
  await expect(page.locator('label').filter({ hasText: 'Statement month' })).toHaveCSS('color', 'rgb(68, 75, 96)');
  if (process.env['UI_PHASE_2_CAPTURE']) {
    await page.screenshot({ path: evidencePath + '/desktop-light.png', animations: 'disabled' });
  }
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  await page.getByRole('button', { name: 'Switch to dark theme' }).click();
  await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(1, 1, 2)');
  await page.setViewportSize({ width: 1024, height: 844 });
  await expect(nav).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(1024);
  await page.setViewportSize({ width: 768, height: 844 });
  await expect(nav).toBeHidden();
  const menu = page.getByRole('button', { name: 'Menu', exact: true });
  await menu.click();
  await expect(page.getByRole('dialog', { name: 'Navigation menu' })).toBeVisible();
  await page.getByRole('button', { name: 'Close navigation' }).click();
  await expect(menu).toBeFocused();
  await page.setViewportSize({ width: 390, height: 844 });
  await menu.focus();
  await page.keyboard.press('Enter');
  await expect(nav.getByRole('link', { name: 'Overview' })).toBeFocused();
  if (process.env['UI_PHASE_2_CAPTURE']) {
    await page.screenshot({ path: evidencePath + '/mobile-dark.png', animations: 'disabled' });
  }
  await page.keyboard.press('Escape');
  await expect(menu).toBeFocused();
  await expect(nav).toBeHidden();
  await page.setViewportSize({ width: 320, height: 760 });
  await menu.click();
  await nav.getByRole('link', { name: 'Pending review' }).click();
  await expect(page.getByRole('heading', { name: 'Pending transaction review' })).toBeVisible();
  await expect(page.getByRole('main')).toBeFocused();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
  await menu.click();
  await nav.getByRole('link', { name: 'Transactions' }).click();
  const ledger = page.getByRole('table');
  await expect(ledger.getByRole('columnheader', { name: 'Amount' })).toBeAttached();
  await expect(ledger.getByRole('row').filter({ hasText: 'Paper & Pine Books' })).toContainText('Gmail');
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
});

test('desktop sidebar persists compact mode and resizes the dashboard canvas', async ({ page }) => {
  await page.setViewportSize({ width: 1024, height: 900 });
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  const nav = page.getByRole('navigation', { name: 'Main navigation' });
  const overview = nav.getByRole('link', { name: 'Overview' });
  const chart = page.locator('app-chart:not(.compact) canvas').first();
  await expect(overview).toHaveAttribute('aria-current', 'page');
  await expect(nav.getByText('Workspace', { exact: true })).toBeVisible();
  await expect(chart).toBeVisible();
  const expandedChartWidth = (await chart.boundingBox())!.width;

  await page.getByRole('button', { name: 'Collapse sidebar' }).press('Enter');
  await expect(nav.getByText('Workspace', { exact: true })).toBeHidden();
  await expect(overview).toHaveAttribute('aria-current', 'page');
  await overview.focus();
  await expect(page.getByRole('tooltip').filter({ hasText: 'Overview' })).toBeVisible();
  await expect.poll(async () => (await chart.boundingBox())!.width).toBeGreaterThan(expandedChartWidth);
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(1024);

  await page.reload();
  await page.getByRole('button', { name: 'Explore demo' }).click();
  const expand = page.getByRole('button', { name: 'Expand sidebar' });
  await expect(expand).toHaveAttribute('aria-expanded', 'false');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('button', { name: 'Menu', exact: true }).click();
  await expect(nav.getByText('Workspace', { exact: true })).toBeVisible();
  await nav.getByRole('link', { name: 'Overview' }).click();
  await expect(nav).toBeHidden();
  await page.setViewportSize({ width: 1024, height: 900 });
  await expand.click();
  await expect.poll(async () => (await chart.boundingBox())!.width).toBe(expandedChartWidth);
});
