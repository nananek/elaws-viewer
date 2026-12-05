import { expect, test } from '@playwright/test';
import {
  REAL_KAISHA_LAW_ID,
  REAL_MINPO_LAW_ID,
  createMockState,
  installApiMocks,
} from './fixtures.js';

/**
 * e-Gov のマークアップに沿った六法組版:
 *   - 条番号と第1項は同じ行（条番号 + 全角スペース + 本文）
 *   - 項番号は e-Gov の表記のまま（第1項は番号なし、第2項は「２」）
 *   - 条・項・号の番号、条文見出し、括弧書きはゴシック
 *   - 地の文と本文中の括弧は明朝。本文中の括弧はグレーで少し小さい
 *   - インデントは margin-left + text-indent のぶら下げ
 */
test.describe('六法の基本組版 (e-Gov markup)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('条番号と第1項は同じ行、項番号は e-Gov のまま', async ({ page }) => {
    await page.goto(`/law/${REAL_MINPO_LAW_ID}`);
    const first = page.locator('[data-anchor="条1/項1"]');
    const second = page.locator('[data-anchor="条1/項2"]');
    await expect(first).toBeVisible();
    await expect(second).toBeVisible();

    // 第1項は条番号と同じ行に全角スペース区切りで続く。
    await expect(first).toContainText(/^第一条　/);
    // 第2項は e-Gov の全角数字。丸数字には変換しない。
    await expect(second).toContainText(/^２　/);

    const style = await first.evaluate((el) => {
      const s = getComputedStyle(el);
      return { paddingLeft: s.paddingLeft, textIndent: s.textIndent };
    });
    expect(style).toEqual({ paddingLeft: '16px', textIndent: '-16px' });
  });

  test('条項号はゴシック、地の文は明朝', async ({ page }) => {
    await page.goto(`/law/${REAL_MINPO_LAW_ID}`);
    const titleFont = await page
      .locator('.law-article-title')
      .first()
      .evaluate((el) => getComputedStyle(el).fontFamily);
    const bodyFont = await page
      .locator('[data-anchor="条1/項1/文1"]')
      .first()
      .evaluate((el) => getComputedStyle(el).fontFamily);

    expect(titleFont.toLowerCase()).toContain('sans');
    expect(bodyFont.toLowerCase()).toMatch(/mincho|serif/);
  });

  test('本文中の括弧は明朝のままグレー・小さめ', async ({ page }) => {
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    const paren = page.locator('.law-paren').first();
    await expect(paren).toBeVisible();

    const style = await paren.evaluate((el) => {
      const s = getComputedStyle(el);
      const parent = getComputedStyle(el.parentElement!);
      return {
        font: s.fontFamily,
        parentFont: parent.fontFamily,
        size: parseFloat(s.fontSize),
        parentSize: parseFloat(parent.fontSize),
        color: s.color,
        parentColor: parent.color,
      };
    });
    expect(style.font).toBe(style.parentFont);
    expect(style.font.toLowerCase()).toMatch(/mincho|serif/);
    expect(style.size).toBeLessThan(style.parentSize);
    expect(style.color).not.toBe(style.parentColor);
  });

  test('号は1字下げ + ぶら下げインデント', async ({ page }) => {
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    const item = page.locator('[data-anchor="条2/項1/号1"]');
    await expect(item).toBeVisible();

    const style = await item.locator('.law-item-line').evaluate((el) => {
      const s = getComputedStyle(el);
      return { paddingLeft: s.paddingLeft, textIndent: s.textIndent };
    });
    expect(style).toEqual({ paddingLeft: '32px', textIndent: '-16px' });
  });
});
