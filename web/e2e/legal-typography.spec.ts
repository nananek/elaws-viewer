import { expect, test } from '@playwright/test';
import {
  REAL_KAISHA_LAW_ID,
  REAL_MINPO_LAW_ID,
  createMockState,
  installApiMocks,
} from './fixtures.js';

/**
 * 六法の基本組版:
 *   - 条文本文（項番号なし）は書き出しを1字下げ
 *   - 項番号付き段落は行頭
 *   - 号は本文より1字下げ、折り返しはさらに下げる（ぶら下げ）
 */
test.describe('六法の基本組版', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('条文本文は1字下げ、項番号付き段落は行頭', async ({ page }) => {
    await page.goto(`/law/${REAL_MINPO_LAW_ID}`);
    const first = page.locator('[data-anchor="条1/項1"]');
    const numbered = page.locator('[data-anchor="条1/項2"]');
    await expect(first).toBeVisible();
    await expect(numbered).toBeVisible();

    expect(await first.evaluate((el) => getComputedStyle(el).textIndent)).toBe('16px');
    expect(await numbered.evaluate((el) => getComputedStyle(el).textIndent)).toBe('0px');
  });

  test('号は1字下げ + ぶら下げインデント', async ({ page }) => {
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    const item = page.locator('[data-anchor="条2/項1/号1"]');
    await expect(item).toBeVisible();

    const style = await item.evaluate((el) => {
      const s = getComputedStyle(el);
      return { paddingLeft: s.paddingLeft, textIndent: s.textIndent };
    });
    expect(style.paddingLeft).toBe('32px');
    expect(style.textIndent).toBe('-16px');
  });
});
