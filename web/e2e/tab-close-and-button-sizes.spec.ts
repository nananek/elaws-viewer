import { expect, test } from '@playwright/test';
import {
  LAW_ID, REAL_KENPO_LAW_ID,
  createMockState, installApiMocks,
} from './fixtures.js';

const MIN_TAP = 44;

async function openTwoTabs(page: import('@playwright/test').Page): Promise<void> {
  await page.goto(`/law/${LAW_ID}`);
  await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();
  await page.waitForResponse(
    (r) => r.url().includes('/api/tabs') && r.request().method() === 'PUT',
  );
  await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
  await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();
  await page.waitForResponse(
    (r) => r.url().includes('/api/tabs') && r.request().method() === 'PUT',
  );
}

test.describe('Tab sheet close buttons', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('close buttons are at least 44×44 and closing removes the tab', async ({ page }) => {
    await page.goto('/');
    await openTwoTabs(page);
    await page.getByTestId('law-tabs-button').click();
    const modal = page.getByTestId('roppo-set-modal');
    await expect(modal).toBeVisible();

    const activeTab = modal.locator('[data-tab-law-id][data-active="1"]');
    const close = activeTab.locator('[data-tab-close]');
    await expect(close).toBeVisible();
    const box = await close.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.width).toBeGreaterThanOrEqual(MIN_TAP);
    expect(box!.height).toBeGreaterThanOrEqual(MIN_TAP);

    await close.click();
    await page.waitForResponse(
      (r) => r.url().includes('/api/tabs') && r.request().method() === 'PUT',
    );
    await expect(modal.locator(`[data-tab-law-id="${REAL_KENPO_LAW_ID}"]`)).toHaveCount(0);
  });
});

test.describe('Global button sizes ≥ 44 px', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('ShortcutHelp ? button is at least 44×44 px', async ({ page }) => {
    await page.goto('/');
    const btn = page.getByTestId('shortcut-help-button');
    await expect(btn).toBeVisible();
    const box = await btn.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.width).toBeGreaterThanOrEqual(MIN_TAP);
    expect(box!.height).toBeGreaterThanOrEqual(MIN_TAP);
  });

  test('ShortcutHelp modal close × button is at least 44×44 px', async ({ page }) => {
    await page.goto('/');
    // Open via the always-on `?` button (g/ chord verified elsewhere).
    await page.getByTestId('shortcut-help-button').click();
    const modal = page.getByTestId('shortcut-help-modal');
    await expect(modal).toBeVisible();
    const closeBtn = modal.locator('button[aria-label="閉じる"]');
    const box = await closeBtn.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.width).toBeGreaterThanOrEqual(MIN_TAP);
    expect(box!.height).toBeGreaterThanOrEqual(MIN_TAP);
  });

  test('InLawSearchModal close × is at least 44×44 px', async ({ page }) => {
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();
    await page.locator('body').press('/');
    const modal = page.getByTestId('in-law-search-modal');
    await expect(modal).toBeVisible();
    const close = page.getByTestId('in-law-search-close');
    const box = await close.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.width).toBeGreaterThanOrEqual(MIN_TAP);
    expect(box!.height).toBeGreaterThanOrEqual(MIN_TAP);
  });
});
