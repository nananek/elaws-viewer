import { expect, test } from '@playwright/test';
import {
  LAW_ID, KENPO_LAW_ID, REAL_KAISHA_LAW_ID, REAL_MINPO_LAW_ID,
  createMockState, installApiMocks,
} from './fixtures.js';

test.describe('Phase 10 PR C — navigation cleanup (#8 #9)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('header exposes all primary destinations', async ({ page }) => {
    await page.goto('/');
    const header = page.locator('header').first();
    for (const name of ['法令一覧', '横断検索', 'ブックマーク', 'タグ', '設定']) {
      await expect(header.getByRole('link', { name })).toBeVisible();
    }
    await expect(header.getByTestId('global-search-button')).toContainText('法令を検索');
  });

  test('LawViewer no longer renders ★ ブックマーク FAB', async ({ page }) => {
    await page.goto(`/law/${LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toHaveText('第一条');
    await expect(page.getByRole('button', { name: /ブックマーク/ })).toHaveCount(0);
  });
});


test.describe('Phase 10 PR C — = AnchorJumpModal + / GlobalLawSearchModal (#4)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('= key opens AnchorJumpModal with 「条」「枝」「項」「号」 field buttons', async ({ page }) => {
    await page.goto(`/law/${LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toHaveText('第一条');

    await page.locator('body').press('=');
    const modal = page.getByTestId('anchor-jump-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('keypad')).toBeVisible();

    // Empty state: natural label shows the placeholder for 条.
    await expect(modal.getByTestId('natural-label')).toContainText('_');
    await expect(modal.getByTestId('natural-label')).toContainText('条');

    await expect(modal.getByTestId('field-btn-article')).toHaveAttribute('aria-pressed', 'true');
    await expect(modal.getByTestId('field-btn-of')).toHaveText('枝');
    await expect(modal.getByTestId('field-btn-of')).toBeDisabled();
    await expect(modal.getByTestId('field-btn-paragraph')).toBeDisabled();
    await expect(modal.getByTestId('field-btn-item')).toBeDisabled();
    await expect(modal.getByTestId('enter-btn')).toHaveText('移動');
  });

  test('typing 2 then 移動 scrolls to 第二条', async ({ page }) => {
    await page.goto(`/law/${LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toHaveText('第一条');

    await page.locator('body').press('=');
    const modal = page.getByTestId('anchor-jump-modal');
    await expect(modal).toBeVisible();

    await page.locator('body').press('2');
    await expect(modal.getByTestId('natural-label')).toContainText('2');
    await page.getByTestId('enter-btn').click();

    await expect(page.getByTestId('anchor-jump-modal')).toHaveCount(0);
    await expect(page.locator('[data-anchor="条2"]')).toBeInViewport();
  });

  test('/ and ? are fully suppressed inside AnchorJumpModal (no other modal opens)', async ({ page }) => {
    await page.goto(`/law/${LAW_ID}`);
    await page.locator('body').press('=');
    const modal = page.getByTestId('anchor-jump-modal');
    await expect(modal).toBeVisible();

    await page.locator('body').press('8');
    await page.locator('body').press('9');
    await page.locator('body').press('9');
    await page.locator('body').press('/');
    await page.locator('body').press('?');

    // Neither in-law search nor GlobalLawSearchModal must open. AnchorJumpModal
    // must remain open with 第899条 still in its label (both keys are no-ops here).
    await expect(page.getByTestId('global-search-modal')).toHaveCount(0);
    await expect(page.getByTestId('in-law-search-modal')).toHaveCount(0);
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('natural-label')).toContainText('899');
  });

  test('? key (no focused input, no modal) opens GlobalLawSearchModal', async ({ page }) => {
    await page.goto('/');
    await page.locator('body').press('?');
    const modal = page.getByTestId('global-search-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('global-search-input')).toBeFocused();
  });

  test('Esc closes the AnchorJumpModal', async ({ page }) => {
    await page.goto(`/law/${KENPO_LAW_ID}`);
    await page.locator('body').press('=');
    await expect(page.getByTestId('anchor-jump-modal')).toBeVisible();
    await page.locator('body').press('Escape');
    await expect(page.getByTestId('anchor-jump-modal')).toHaveCount(0);
  });
});

test.describe('Phase 10 PR C — 条文ジャンプの欄選択 (民法 real fixture)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  async function openJump(page: import('@playwright/test').Page) {
    await page.goto(`/law/${REAL_MINPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条899/頭"]').first()).toBeVisible();
    await page.getByTestId('anchor-jump-button').click();
    const modal = page.getByTestId('anchor-jump-modal');
    await expect(modal).toBeVisible();
    return modal;
  }

  test('899条の2 第1項: 「の」→2→「項」→1 でジャンプできる', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9']) await page.locator('body').press(k);

    await expect(modal.getByTestId('field-btn-of')).toBeEnabled();
    await expect(modal.getByTestId('field-btn-paragraph')).toBeEnabled();

    await modal.getByTestId('field-btn-of').click();
    await page.locator('body').press('2');
    await modal.getByTestId('field-btn-paragraph').click();
    await page.locator('body').press('1');

    await expect(modal.getByTestId('natural-label')).toContainText('899条の2');
    await expect(modal.getByTestId('natural-label')).toContainText('1項');
    await page.getByTestId('enter-btn').click();

    await expect(page.getByTestId('anchor-jump-modal')).toHaveCount(0);
    await expect(page.locator('[data-anchor="条899_2/項1"]').first()).toBeInViewport();
  });

  test('899条1項: 「の」を飛ばして「項」を直接選べる', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9']) await page.locator('body').press(k);

    await modal.getByTestId('field-btn-paragraph').click();
    await page.locator('body').press('1');
    await expect(modal.getByTestId('natural-label')).toContainText('899条　1項');
    await page.getByTestId('enter-btn').click();

    await expect(page.getByTestId('anchor-jump-modal')).toHaveCount(0);
    await expect(page.locator('[data-anchor="条899/項1"]').first()).toBeInViewport();
  });

  test('400: の・号は無効、項は選べる', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['4', '0', '0']) await page.locator('body').press(k);

    await expect(modal.getByTestId('field-btn-of')).toBeDisabled();
    await expect(modal.getByTestId('field-btn-item')).toBeDisabled();
    await expect(modal.getByTestId('field-btn-paragraph')).toBeEnabled();

    // `.` は条 → 項 の区切り。第400条には項が1つだけでも入力できる。
    await page.locator('body').press('.');
    await expect(modal.getByTestId('field-btn-paragraph')).toHaveAttribute('aria-pressed', 'true');
    await expect(modal.getByTestId('natural-label')).toContainText('400条');
    await expect(modal.getByTestId('natural-label')).toContainText('項');
    await page.locator('body').press('1');
    await page.getByTestId('enter-btn').click();
    await expect(page.locator('[data-anchor="条400/項1"]').first()).toBeInViewport();
  });

  test('899 + advances to の (physical keyboard shortcut)', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9']) await page.locator('body').press(k);

    await expect(modal.getByTestId('field-btn-of')).toBeEnabled();
    await expect(modal.getByTestId('plus-btn')).toContainText('の');
    await page.locator('body').press('+');
    await expect(modal.getByTestId('field-btn-of')).toHaveAttribute('aria-pressed', 'true');
    await expect(modal.getByTestId('natural-label')).toContainText('の');
  });

  test('899 + 2 . 1 → 第899条の2 第1項 (PC numpad)', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9', '+', '2', '.', '1']) {
      await page.locator('body').press(k);
    }
    await expect(modal.getByTestId('natural-label')).toContainText('899条の2');
    await expect(modal.getByTestId('natural-label')).toContainText('1項');
  });

  test('Backspace from の field rewinds to article field', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9', '+']) {
      await page.locator('body').press(k);
    }
    await expect(modal.getByTestId('field-btn-of')).toHaveAttribute('aria-pressed', 'true');

    // Backspace with empty の rewinds to article field.
    await page.locator('body').press('Backspace');
    await expect(modal.getByTestId('field-btn-article')).toHaveAttribute('aria-pressed', 'true');
    await expect(modal.getByTestId('natural-label')).toContainText('899');
    // Next backspace deletes the last digit.
    await page.locator('body').press('Backspace');
    await expect(modal.getByTestId('natural-label')).toContainText('89');
    await expect(modal.getByTestId('natural-label')).not.toContainText('899');
  });

  test('2.1.1 → 第2条 第1項 第1号 (PC numpad dot separator)', async ({ page }) => {
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    await expect(page.locator('[data-anchor="条2/頭"]').first()).toBeVisible();
    await page.getByTestId('anchor-jump-button').click();
    const modal = page.getByTestId('anchor-jump-modal');
    await expect(modal).toBeVisible();

    for (const k of ['2', '.', '1', '.', '1']) {
      await page.locator('body').press(k);
    }
    await expect(modal.getByTestId('natural-label')).toContainText('2条');
    await expect(modal.getByTestId('natural-label')).toContainText('1項');
    await expect(modal.getByTestId('natural-label')).toContainText('1号');
    await page.getByTestId('enter-btn').click();
    await expect(page.locator('[data-anchor="条2/項1/号1"]').first()).toBeInViewport();
  });

  test('jump target briefly flashes and then returns to normal', async ({ page }) => {
    const modal = await openJump(page);
    for (const k of ['8', '9', '9']) await page.locator('body').press(k);
    await modal.getByTestId('field-btn-paragraph').click();
    await page.locator('body').press('1');
    await page.getByTestId('enter-btn').click();

    const target = page.locator('[data-anchor="条899/項1"]').first();
    await expect(target).toBeInViewport();
    await expect(target).toHaveClass(/anchor-flash/);
    await expect(target).not.toHaveClass(/anchor-flash/, { timeout: 2_000 });
  });
});

test.describe('Phase 10 PR C — Settings UI rewrite (#10)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('Settings page exposes ファイルを選ぶ button and インポート実行 (disabled until selection)', async ({ page }) => {
    await page.goto('/settings');
    const choose = page.getByRole('button', { name: 'ファイルを選ぶ' });
    const exec = page.getByRole('button', { name: 'インポート実行' });
    await expect(choose).toBeVisible();
    await expect(exec).toBeVisible();
    await expect(exec).toBeDisabled();
  });

  test('Settings page selecting a file enables インポート実行 and shows the name', async ({ page }) => {
    await page.goto('/settings');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'sample.json',
      mimeType: 'application/json',
      buffer: Buffer.from(JSON.stringify({ version: 1 }), 'utf8'),
    });
    await expect(page.getByTestId('selected-file')).toContainText('sample.json');
    await expect(page.getByRole('button', { name: 'インポート実行' })).toBeEnabled();
  });

  test('Settings page renders MergeStats result after a successful import', async ({ page }) => {
    await page.route('**/api/import', (r) =>
      r.fulfill({
        status: 200,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          ok: true,
          stats: {
            selections: { created: 12, updated: 3, skipped: 47 },
            bookmarks: { created: 0, updated: 1, skipped: 2 },
            tags: { created: 1, updated: 0, skipped: 0 },
            tagEntities: { updated: 0 },
            downloads: { created: 2, updated: 1, skipped: 0 },
            organizables: { created: 0, updated: 0, skipped: 0 },
            tabs: { updated: 0 },
            errors: [],
          },
        }),
      }),
    );

    await page.goto('/settings');
    await page.locator('input[type="file"]').setInputFiles({
      name: 'data.json',
      mimeType: 'application/json',
      buffer: Buffer.from(JSON.stringify({ version: 1 }), 'utf8'),
    });
    await page.getByRole('button', { name: 'インポート実行' }).click();

    const result = page.getByTestId('merge-result');
    await expect(result).toBeVisible();
    await expect(result).toContainText('新規 12 / 更新 3 / スキップ 47');
    await expect(result).toContainText('ハイライト');
    await expect(result).toContainText('ブックマーク');
  });
});

test.describe('Phase 10 PR C — Home + AddLawModal (#6)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('Home page renders + 法令を追加 button and the empty state', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByTestId('add-law-button')).toBeVisible();
    await expect(page.getByRole('heading', { name: 'まだ法令がありません' })).toBeVisible();
  });

  test('Clicking + 法令を追加 opens AddLawModal', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('add-law-button').click();
    await expect(page.getByTestId('add-law-modal')).toBeVisible();
    await expect(page.getByTestId('add-law-search-input')).toBeFocused();
  });
});
