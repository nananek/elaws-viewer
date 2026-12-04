import { expect, test } from '@playwright/test';
import { createMockState, installApiMocks } from './fixtures.js';

test.describe('Authentication gate', () => {
  test('anonymous users see the login form and can sign in', async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
    // Override the default signed-in mock: this spec starts anonymous.
    await page.route('**/api/auth/me', (r) =>
      r.fulfill({
        status: 401,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ error: 'authentication required', code: 'unauthorized' }),
      }),
    );

    await page.goto('/');
    await expect(page.getByRole('heading', { name: 'ログイン' })).toBeVisible();

    await page.getByLabel('ユーザー名').fill('me');
    await page.locator('#password').fill('pw');
    await page.getByRole('button', { name: 'ログイン' }).click();

    await expect(page.getByTestId('add-law-button')).toBeVisible();
  });

  test('wrong credentials show an inline error and stay on the login form', async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
    await page.route('**/api/auth/me', (r) =>
      r.fulfill({ status: 401, headers: { 'content-type': 'application/json' }, body: '{}' }),
    );
    await page.route('**/api/auth/login', (r) =>
      r.fulfill({
        status: 401,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ error: 'invalid username or password', code: 'invalid_credentials' }),
      }),
    );

    await page.goto('/');
    await page.getByLabel('ユーザー名').fill('me');
    await page.locator('#password').fill('nope');
    await page.getByRole('button', { name: 'ログイン' }).click();

    await expect(page.getByRole('alert')).toContainText('invalid username or password');
    await expect(page.getByRole('heading', { name: 'ログイン' })).toBeVisible();
  });
});
