import { expect, test } from '@playwright/test';

test('finance shell preserves theme, keyboard navigation and readable mobile layouts', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 960 });
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  const nav = page.getByRole('navigation', { name: 'Main navigation' });
  await expect(page.getByRole('button', { name: 'Menu', exact: true })).toBeHidden();
  await expect(nav.getByRole('link', { name: 'Accounts' }).locator('svg')).toBeVisible();
  await expect(page.locator('canvas')).toHaveCount(2);
  await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(247, 244, 237)');
  if (process.env['UI_PHASE_2_CAPTURE']) {
    await page.screenshot({ path: '../evidence/phase-02/ui-ux/desktop-light.png' });
  }
  await page.getByRole('button', { name: 'Switch to dark theme' }).click();
  await expect(page.locator('body')).toHaveCSS('background-color', 'rgb(32, 31, 28)');
  await page.setViewportSize({ width: 390, height: 844 });
  const menu = page.getByRole('button', { name: 'Menu', exact: true });
  await menu.focus();
  await page.keyboard.press('Enter');
  await expect(nav.getByRole('link', { name: 'Overview' })).toBeFocused();
  if (process.env['UI_PHASE_2_CAPTURE']) {
    await page.screenshot({ path: '../evidence/phase-02/ui-ux/mobile-dark.png' });
  }
  await page.keyboard.press('Escape');
  await expect(menu).toBeFocused();
  await expect(nav).toBeHidden();
  await page.setViewportSize({ width: 320, height: 760 });
  await menu.click();
  await nav.getByRole('link', { name: 'Pending review' }).click();
  await expect(page.getByRole('heading', { name: 'Pending transaction review' })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(320);
});
