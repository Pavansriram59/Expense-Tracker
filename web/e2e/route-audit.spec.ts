import { expect, test } from '@playwright/test';
import { resolve } from 'node:path';

const publicRoutes = [
  ['/login', 'Welcome back'], ['/register', 'Create an account'], ['/forgot-password', 'Reset password'],
] as const;
const workspaceRoutes = [
  ['/dashboard', 'Financial overview'], ['/accounts', 'Accounts'], ['/transactions', 'Transactions'],
  ['/transactions/review', 'Pending review'], ['/transactions/review/demo', 'Pending review'],
  ['/categories', 'Categories'], ['/budgets', 'Budgets'], ['/savings-goals', 'Savings goals'],
  ['/analytics', 'Analytics'], ['/recurring', 'Recurring payments'], ['/splits', 'Split expenses'],
  ['/settings', 'Settings'], ['/settings/gmail', 'Connected accounts'], ['/settings/gmail/demo', 'Connected accounts'],
] as const;

const goal = {
  id: 'audit-goal', name: 'Emergency fund', currency: 'INR', target_amount: '20000.00',
  contributed: '7500.00', remaining: '12500.00', progress_percent: '37.50',
  completed: false, target_date: '2027-06-30',
};
const schedule = {
  id: 'audit-schedule', name: 'Internet plan', account_id: 'audit-account', transaction_type: 'EXPENSE',
  amount: '999.00', currency: 'INR', frequency: 'MONTHLY', status: 'ACTIVE', version: 1,
  start_date: '2026-11-20', end_date: null, next_due_date: '2027-01-20', category: 'Utilities', reminder_days: 3,
};
const responses: Record<string, unknown> = {
  '/savings-goals': [goal],
  '/analytics/report': {
    currency: 'INR', date_from: '2026-10-01', date_to: '2026-12-31', income: '180000.00',
    expenses: '91500.00', savings: '88500.00', budgets: [], goals: [goal],
    categories: [{ name: 'Groceries', amount: '48000.00' }, { name: 'Travel', amount: '43500.00' }],
    trend: [
      { month: '2026-10', income: '60000.00', expenses: '29500.00' },
      { month: '2026-11', income: '60000.00', expenses: '32000.00' },
      { month: '2026-12', income: '60000.00', expenses: '30000.00' },
    ],
  },
  '/recurring/sync': {
    schedules: [schedule], preferences: { enabled: true, lead_days: 3 }, more_due: false,
    upcoming: [{ id: 'audit-payment', name: schedule.name, schedule_id: schedule.id,
      transaction_type: 'EXPENSE', due_date: '2026-12-20', amount: schedule.amount, currency: 'INR',
      status: 'DUE', reminder_visible: true, dismissed: false, attempts: 0 }],
  },
  '/accounts': [{ id: schedule.account_id, name: 'Audit savings', account_type: 'BANK',
    opening_balance: '10000.00', current_balance: '10000.00', currency: 'INR', is_archived: false }],
  '/categories': [],
};

test('every TrueSpend route fits desktop and mobile with synthetic data', async ({ page }) => {
  test.setTimeout(150_000);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.clock.setFixedTime(new Date('2026-12-20T12:00:00Z'));
  await page.addInitScript(() => {
    const theme = sessionStorage.getItem('audit-theme');
    if (theme) localStorage.setItem('canopy-theme', theme);
  });
  const missingFixtures: string[] = [];
  await page.route('**/api/v1/**', async route => {
    const path = new URL(route.request().url()).pathname.replace('/api/v1', '');
    if (!(path in responses)) {
      missingFixtures.push(path);
      await route.abort();
      return;
    }
    await route.fulfill({ json: responses[path] });
  });
  const errors: string[] = [];
  page.on('pageerror', error => errors.push(error.message));
  const capture = process.env['UI_AUDIT_CAPTURE'];

  async function inspect(path: string, title: string, theme: string): Promise<void> {
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(title);
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
    for (const width of [320, 768, 1440]) {
      await page.setViewportSize({ width, height: 960 });
      await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth), {
        message: path + ' at ' + width + 'px in ' + theme,
      }).toBe(width);
    }
    if (capture && theme === 'dark' && !path.endsWith('/demo')) {
      await page.getByRole('status').filter({ hasText: /^Loading/ }).first().waitFor({ state: 'hidden' });
      await page.screenshot({
        path: resolve(capture, path.slice(1).replaceAll('/', '-') + '.png'),
        animations: 'disabled', fullPage: true,
      });
    }
  }

  for (const theme of ['dark', 'light']) {
    await page.goto('/login');
    await page.evaluate(value => sessionStorage.setItem('audit-theme', value), theme);
    for (const [path, title] of publicRoutes) {
      await page.goto(path);
      await inspect(path, title, theme);
    }
    await page.goto('/login');
    await page.getByRole('button', { name: 'Explore demo' }).click();
    await expect(page).toHaveURL(/\/dashboard$/);

    // Use the browser history entry point to keep the intentionally in-memory demo session.
    const navigate = async (path: string, destination = path) => {
      await page.evaluate(url => {
        history.pushState(null, '', url);
        dispatchEvent(new PopStateEvent('popstate'));
        scrollTo(0, 0);
      }, path);
      await expect(page).toHaveURL(new RegExp(destination + '$'));
    };

    await navigate('/settings/gmail');
    await page.getByRole('button', { name: 'Connect synthetic Gmail' }).click();
    await page.getByRole('button', { name: 'Import now' }).click();
    await expect(page.getByText('Synthetic import complete.')).toBeVisible();
    for (const [path, title] of workspaceRoutes) {
      await navigate(path);
      await inspect(path, title, theme);
      const profile = page.getByRole('button', { name: 'Profile menu' });
      const profileMenu = page.getByRole('menu', { name: 'Profile' });
      for (const width of [320, 1440]) {
        await page.setViewportSize({ width, height: 960 });
        await profile.click();
        await expect(profileMenu).toBeVisible();
        await profile.click();
        await expect(profileMenu).toBeHidden();
      }
      if (path === '/analytics') {
        const disclosure = page.getByRole('button', { name: 'Monthly figures', exact: true });
        const figures = page.getByRole('region', { name: 'Analytics monthly figures' });
        await expect(figures).toBeHidden();
        await disclosure.press('Enter');
        await expect(figures).toContainText('29,500');
        await disclosure.press('Space');
        await expect(figures).toBeHidden();
        const categories = page.getByRole('button', { name: 'All category totals' });
        await categories.press('Enter');
        await expect(page.getByText('Groceries', { exact: true })).toBeVisible();
      }
    }
    for (const path of ['/', '/missing-audit-route']) {
      await navigate(path, '/dashboard');
    }
  }
  expect(missingFixtures).toEqual([]);
  expect(errors).toEqual([]);
});
