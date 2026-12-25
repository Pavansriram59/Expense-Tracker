import { expect, test } from '@playwright/test';

for (const layout of ['desktop', 'touch'] as const) {
  test.describe(layout, () => {
    if (layout === 'touch') test.use({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
    else test.use({ viewport: { width: 1440, height: 960 } });

    test.beforeEach(async ({ page }) => {
      await page.goto('/login');
      await page.getByRole('button', { name: 'Explore demo' }).click();
    });

    test('selects and the profile menu dismiss without losing selections', async ({ page }) => {
      const activate = layout === 'touch' ? 'tap' : 'click';
      // CDK Dialog excludes background controls from the accessibility tree while the list owns focus.
      const month = page.getByRole('combobox', { name: 'Statement month', includeHidden: true });
      const list = page.getByRole('listbox');
      await month[activate]();
      await expect(list).toBeVisible();
      await month[activate]();
      await expect(list).toBeHidden();

      const navigate = (path: string) => page.evaluate(url => {
        history.pushState(null, '', url);
        dispatchEvent(new PopStateEvent('popstate'));
      }, path);
      await navigate('/transactions');
      const type = page.getByRole('combobox', { name: 'Type', exact: true, includeHidden: true });
      const source = page.getByRole('combobox', { name: 'Source', exact: true, includeHidden: true });
      const profile = page.getByRole('button', { name: 'Profile menu', includeHidden: true });
      const menu = page.getByRole('menu', { name: 'Profile' });
      // On narrow screens the lists stack; start with the lower trigger so the next remains reachable.
      const [first, next] = layout === 'touch' ? [source, type] : [type, source];
      const [firstLabel, nextLabel] = layout === 'touch' ? ['Source', 'Type'] : ['Type', 'Source'];
      await first[activate]();
      await expect(list).toBeVisible();
      await next[activate]();
      await expect(page.getByRole('listbox', { name: firstLabel, exact: true })).toBeHidden();
      await expect(page.getByRole('listbox', { name: nextLabel, exact: true })).toBeVisible();
      await profile[activate]();
      await expect(list).toBeHidden();
      await expect(menu).toBeVisible();
      await type[activate]();
      await expect(menu).toBeHidden();
      await expect(list).toBeVisible();
      await page.getByRole('heading', { level: 1, includeHidden: true }).first()[activate]();
      await expect(list).toBeHidden();

      await type.press('ArrowDown');
      await expect(list).toBeFocused();
      await page.keyboard.press('Escape');
      await expect(list).toBeHidden();
      await expect(type).toBeFocused();
      await type[activate]();
      await list.getByRole('option', { name: 'Income', exact: true })[activate]();
      await expect(list).toBeHidden();
      await expect(type).toContainText('Income');

      await type[activate]();
      await navigate('/transactions?overlay-check=1');
      await expect(list).toBeHidden();
      await expect(type).toContainText('Income');
      await profile[activate]();
      await expect(menu).toBeVisible();
      await navigate('/accounts');
      await expect(menu).toBeHidden();

      await page.getByRole('button', { name: 'Add account' })[activate]();
      const dialog = page.getByRole('dialog', { name: 'Add account', exact: true, includeHidden: true });
      const accountType = dialog.getByRole('combobox', { name: 'Account type' });
      await accountType[activate]();
      await list.getByRole('option', { name: 'Wallet' })[activate]();
      await expect(accountType).toContainText('Wallet');
      await accountType[activate]();
      const name = dialog.getByRole('textbox', { name: 'Name', exact: true, includeHidden: true });
      await name[activate]();
      await expect(list).toBeHidden();
      await expect(dialog).toBeVisible();
      await expect(name).toBeFocused();
      await expect(accountType).toContainText('Wallet');
    });

    test('shell tooltip uses one theme-aware overlay and dismisses without taking focus', async ({ page }) => {
      const appearance = page.getByRole('button', { name: /Switch to .* theme/ });
      const tooltip = page.getByRole('tooltip', { name: 'Change appearance' });
      await appearance.focus();
      await expect(tooltip).toBeVisible();
      await expect(tooltip).toHaveCSS('font-size', '12px');
      await expect(appearance).not.toHaveAttribute('title', /.+/);
      await expect(page.getByRole('tooltip')).toHaveCount(1);
      const darkBackground = await tooltip.evaluate(el => getComputedStyle(el).backgroundColor);
      const arrow = await tooltip.locator('svg').boundingBox();
      const box = await tooltip.boundingBox();
      expect(arrow && box).toBeTruthy();
      expect(arrow!.x + arrow!.width / 2).toBeCloseTo(box!.x + box!.width / 2, 0);
      expect(arrow!.y + arrow!.height).toBeCloseTo(box!.y, 0);
      await page.keyboard.press('Escape');
      await expect(tooltip).toBeHidden();
      await expect(appearance).toBeFocused();

      const profile = page.getByRole('button', { name: 'Profile menu' });
      await profile.focus();
      await appearance.focus();
      await expect(tooltip).toBeVisible();
      await appearance[layout === 'touch' ? 'tap' : 'click']();
      await expect(tooltip).toBeHidden();
      await profile.focus();
      await appearance.focus();
      await expect(tooltip).toBeVisible();
      expect(await tooltip.evaluate(el => getComputedStyle(el).backgroundColor)).not.toBe(darkBackground);
      await profile.focus();
      await expect(tooltip).toBeHidden();

      if (layout === 'desktop') {
        await page.getByRole('button', { name: 'Collapse sidebar' }).click();
        const accounts = page.getByRole('link', { name: 'Accounts', exact: true });
        await accounts.hover();
        const sidebarTip = page.getByRole('tooltip', { name: 'Accounts' });
        await expect(sidebarTip).toBeVisible();
        await expect(sidebarTip).toHaveAttribute('data-side', 'right');
        const tipBounds = await sidebarTip.boundingBox();
        const anchor = await accounts.boundingBox();
        expect(tipBounds!.x).toBeGreaterThan(anchor!.x + anchor!.width);
        await page.mouse.move(600, 50);
        await expect(sidebarTip).toBeHidden();
      }
    });
  });
}
