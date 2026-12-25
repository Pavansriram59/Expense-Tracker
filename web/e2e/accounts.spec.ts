import { expect, test } from '@playwright/test';

test('account cards fit desktop and mobile and the row menu restores keyboard focus', async ({ page }) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Accounts' }).click();
  const grid = page.getByRole('region', { name: 'Your accounts' });
  const cards = grid.getByRole('article');
  await expect(cards).toHaveCount(4);
  for (const type of ['Bank account', 'Cash', 'Credit card', 'Digital wallet']) {
    await expect(cards.getByText(type, { exact: true })).toBeVisible();
  }
  await expect(grid.getByRole('article', { name: 'Everyday credit card' })).toContainText('Card debt');
  await expect(page.getByRole('region', { name: 'Active account balances' })).toContainText('Asset balances');

  const trigger = page.getByRole('button', { name: 'Actions for Everyday savings' });
  const menu = page.getByRole('menu', { name: 'Actions for Everyday savings' });
  await trigger.press('ArrowDown');
  await expect(menu.getByRole('menuitem', { name: 'View details' })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(menu).toBeHidden();
  await expect(trigger).toBeFocused();
  await trigger.click();
  await trigger.click();
  await expect(menu).toBeHidden();
  await trigger.click();
  await page.getByRole('heading', { level: 1 }).click();
  await expect(menu).toBeHidden();
  await trigger.click();
  await menu.getByRole('menuitem', { name: 'View details' }).click();
  await expect(menu).toBeHidden();
  const details = page.getByRole('dialog', { name: 'Everyday savings' });
  await expect(details).toContainText('Current balance');
  await details.getByRole('button', { name: 'Close' }).click();
  await expect(trigger).toBeFocused();

  for (const [width, columns] of [[1440, 4], [768, 2], [320, 1]] as const) {
    await page.setViewportSize({ width, height: 900 });
    await expect.poll(() => grid.evaluate(node => getComputedStyle(node).gridTemplateColumns.split(' ').length)).toBe(columns);
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth)).toBe(width);
  }
  await page.getByRole('button', { name: 'Switch to light theme' }).click();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'light');
  await trigger.click();
  await expect(menu).toBeInViewport({ ratio: 1 });
});
