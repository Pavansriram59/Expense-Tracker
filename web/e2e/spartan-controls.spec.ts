import { expect, test } from '@playwright/test';

test('keyboard select, dialog validation, toast dismissal, and profile menu retain focus', async ({ page }) => {
  await page.goto('/login');
  await page.getByRole('button', { name: 'Explore demo' }).click();
  const profile = page.getByRole('button', { name: 'Profile menu' });
  await profile.press('ArrowDown');
  await expect(page.getByRole('menuitem', { name: 'Profile settings' })).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(profile).toBeFocused();

  await page.getByRole('navigation', { name: 'Main navigation' }).getByRole('link', { name: 'Accounts' }).click();
  const opener = page.getByRole('button', { name: 'Add account' });
  await opener.press('Enter');
  const dialog = page.getByRole('dialog', { name: 'Add account', exact: true });
  const name = dialog.getByLabel('Name', { exact: true });
  await expect(name).toBeFocused();
  await dialog.getByRole('button', { name: 'Save', exact: true }).click();
  await expect(name).toHaveAccessibleDescription('Enter a valid name.');
  await expect(name).toHaveAttribute('aria-invalid', 'true');
  await name.fill('Keyboard account');
  await dialog.getByLabel('Opening balance (INR)').fill('25');

  const accountType = dialog.getByRole('combobox', { name: 'Account type' });
  await accountType.press('Enter');
  const list = page.getByRole('listbox', { name: 'Account type' });
  await expect(list).toBeFocused();
  await expect(list).toHaveAttribute('aria-activedescendant', /brn-select-item-/);
  await page.keyboard.press('End');
  await page.keyboard.press('Enter');
  await expect(accountType).toContainText('Wallet');
  await expect(accountType).toBeFocused();

  await dialog.getByRole('button', { name: 'Save', exact: true }).press('Enter');
  await expect(dialog).toBeHidden();
  await expect(opener).toBeFocused();
  await expect(page.getByRole('heading', { name: 'Keyboard account' })).toBeVisible();
  await expect(page.getByText('Saved.', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Dismiss', exact: true }).click();
  await expect(page.getByText('Saved.', { exact: true })).toBeHidden();
});
