import { expect, test, type Locator } from '@playwright/test';
import {
  REAL_KAISHA_LAW_ID, createMockState, installApiMocks,
} from './fixtures.js';

/**
 * Inline spans can wrap. `boundingBox()` returns the union of every line box,
 * so a wrapped definition starts at the left edge of a later line and makes the
 * gap look negative. The visual gap belongs to the first line, so measure the
 * first client rect instead.
 */
async function firstLineRect(locator: Locator) {
  return locator.evaluate((el) => {
    const rect = el.getClientRects()[0];
    if (!rect) return null;
    return { x: rect.x, y: rect.y, width: rect.width, height: rect.height };
  });
}

test.describe('会社法第二条 — itemSentence間スペース (regression: 「一 会社株式会社…」)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('号1 (会社) の「会社」と「株式会社、合名会社…」の間に視覚的なスペースがある', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    await page.locator('[data-anchor="条2/項1/号1"]').waitFor({ state: 'visible' });

    // The 2 itemSentence spans are 「会社」 (term) and 「株式会社、合名会社、合資会社又は合同会社をいう。」 (def)
    const term = page.locator('[data-anchor="条2/項1/号1/文1"]');
    const def = page.locator('[data-anchor="条2/項1/号1/文2"]');
    await expect(term).toHaveText('会社');
    await expect(def).toContainText('株式会社、合名会社');

    const termRect = await firstLineRect(term);
    const defRect = await firstLineRect(def);
    if (!termRect || !defRect) throw new Error('rect missing');
    // If the definition starts on the same line, the 全角スペース must leave a gap.
    if (Math.abs(termRect.y - defRect.y) < 4) {
      const gap = defRect.x - (termRect.x + termRect.width);
      expect(gap).toBeGreaterThan(3);
    }
    // If wrapped to a new line, that's also fine — the spacer was rendered.
  });

  test('itemTitle (「一」) の本文は号番号 + 全角スペースの位置に揃う', async ({ page }) => {
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    await page.locator('[data-anchor="条2/項1/号1"]').waitFor({ state: 'visible' });
    const title = page.locator('[data-anchor="条2/項1/号1/番号"]');
    const term = page.locator('[data-anchor="条2/項1/号1/文1"]');
    await expect(title).toHaveText('一');
    const titleRect = await firstLineRect(title);
    const termRect = await firstLineRect(term);
    if (!titleRect || !termRect) throw new Error('rect missing');
    if (Math.abs(titleRect.y - termRect.y) < 4) {
      // e-Gov の item 行は「一　会社…」。番号の1字 + 全角スペース1字ぶん
      // 右から本文が始まる（e-Gov の実測値も 32px / 16px フォント）。
      const offset = termRect.x - titleRect.x;
      expect(offset).toBeGreaterThanOrEqual(30);
      expect(offset).toBeLessThanOrEqual(34);
    }
  });
});
