import { expect, test } from '@playwright/test';
import { createMockState, installApiMocks } from './fixtures.js';

test.describe('API token management', () => {
  test('creates a token, shows it once, lists it, and deletes it', async ({ page }) => {
    await installApiMocks(page, createMockState());
    await page.goto('/settings');

    const section = page.getByTestId('api-tokens-section');
    await expect(section).toBeVisible();
    await expect(section).toContainText('/mcp');
    await expect(section).toContainText('まだトークンはありません。');

    await page.getByLabel('トークン名').fill('Claude Desktop');
    await page.getByRole('button', { name: 'トークンを作成' }).click();

    await expect(page.getByTestId('new-api-token')).toContainText('elaws_pat_test_raw_token');
    await expect(page.getByTestId('new-api-token')).toContainText('一度だけ表示されます');
    await expect(page.getByTestId('api-token-list')).toContainText('Claude Desktop');

    page.once('dialog', (dialog) => void dialog.accept());
    await page.getByRole('button', { name: 'トークン Claude Desktop を削除' }).click();

    await expect(page.getByTestId('api-token-list')).toHaveCount(0);
    await expect(page.getByText('まだトークンはありません。')).toBeVisible();
  });

  test('rejects an invalid expiry without calling the API', async ({ page }) => {
    await installApiMocks(page, createMockState());
    await page.goto('/settings');

    await page.getByLabel('トークン名').fill('Invalid expiry');
    await page.getByLabel('有効期限（日）').fill('0');
    await page.getByRole('button', { name: 'トークンを作成' }).click();

    await expect(page.getByTestId('api-tokens-section').getByRole('alert')).toContainText(
      '有効期限は 1〜3650 日の整数で指定してください',
    );
    await expect(page.getByTestId('new-api-token')).toHaveCount(0);
  });
});
