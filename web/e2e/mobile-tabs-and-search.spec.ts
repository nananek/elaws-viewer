import { expect, test } from '@playwright/test';
import {
  REAL_KAISHA_LAW_ID,
  REAL_KENPO_LAW_ID,
  createMockState,
  installApiMocks,
} from './fixtures.js';

/**
 * Two reported mobile/PWA bugs:
 *
 *   1. Switching laws is impossible because tabs get hidden with no way
 *      to reveal them. The tab bar used `flex-wrap`, so on a narrow
 *      screen many tabs piled into extra rows that grew downward; with
 *      no scroll/overflow affordance those rows pushed the viewer down
 *      and off-screen. Fix: single-row, horizontally-scrollable strip
 *      (`flex-nowrap overflow-x-auto`, tabs `shrink-0`).
 *
 *   2. In-law text search was `/`-only — there was no clickable button,
 *      so on a phone (no physical keyboard) the feature was unreachable.
 *      Fix: a "🔍 検索" button in the viewer header next to "条文ジャンプ".
 */

// A phone-sized viewport — the environment where both bugs were reported.
const PHONE = { width: 390, height: 740 };

test.describe('Mobile: tab sheet', () => {
  const MANY_TABS = Array.from({ length: 12 }, (_, i) => ({
    lawId: `SEED_LAW_${i}`,
    title: `とても長い法令名のサンプル第${i}号（民法・会社法・刑事訴訟法）`,
  }));

  test('the タブ button opens the sheet with all open tabs', async ({ page }) => {
    const state = createMockState();
    state.tabs = [...MANY_TABS];
    await installApiMocks(page, state);
    await page.setViewportSize(PHONE);
    await page.goto('/');

    await page.getByTestId('law-tabs-button').click();
    const modal = page.getByTestId('roppo-set-modal');
    await expect(modal).toBeVisible();
    await expect(modal.locator('[data-tab-law-id]')).toHaveCount(MANY_TABS.length);
    await expect(
      modal.locator(`[data-tab-law-id="${MANY_TABS[MANY_TABS.length - 1]!.lawId}"]`),
    ).toHaveCount(1);
  });
});

test.describe('Mobile: in-law search reachable via button (no keyboard)', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('floating "検索" button opens the in-law search modal and it works', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    // No keyboard press — tap the button, the way a phone user would.
    const searchBtn = page.getByTestId('in-law-search-button');
    await expect(searchBtn).toBeVisible();
    await searchBtn.click();

    const modal = page.getByTestId('in-law-search-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('in-law-search-input')).toBeFocused();

    // It actually searches: 憲法に「国民」は頻出。
    await modal.getByTestId('in-law-search-input').fill('国民');
    const cards = modal.getByTestId('in-law-search-card');
    await expect(cards.first()).toBeVisible();

    // Clicking a hit jumps and closes the modal.
    await cards.first().click();
    await expect(modal).toHaveCount(0);
  });

  test('search modal never exceeds the viewport width (no broken overflow)', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    await page.getByTestId('in-law-search-button').click();
    const modal = page.getByTestId('in-law-search-modal');
    await expect(modal).toBeVisible();

    // The dialog box must fit inside the viewport. With the old
    // `w-full mx-4` the box was 100% + 32px wide and spilled past the
    // right edge, creating a horizontal scrollbar on <html>.
    const box = await modal.locator('> div').first().boundingBox();
    expect(box).not.toBeNull();
    expect(box!.x).toBeGreaterThanOrEqual(0);
    expect(box!.x + box!.width).toBeLessThanOrEqual(PHONE.width + 0.5);

    // And the document itself must not have gained horizontal scroll.
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(1);
  });
});

test.describe('Mobile: tab button reachable from the header', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    state.tabs = [
      { lawId: REAL_KAISHA_LAW_ID, title: '会社法' },
      { lawId: REAL_KENPO_LAW_ID, title: '日本国憲法' },
    ];
    await installApiMocks(page, state);
  });

  test('after scrolling, the tab button still switches laws', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    await page
      .locator('section.flex-1.overflow-y-auto')
      .evaluate((el) => { el.scrollTop = 400; });
    await page.getByTestId('law-tabs-button').click();
    const modal = page.getByTestId('roppo-set-modal');
    await expect(modal).toBeVisible();
    await modal.locator(`[data-tab-law-id="${REAL_KAISHA_LAW_ID}"]`).click();
    await expect(page).toHaveURL(new RegExp(`/law/${REAL_KAISHA_LAW_ID}`));
  });
});

test.describe('条文ジャンプ must not scroll the chrome off-screen', () => {
  // The actual reported trigger: tabs vanished specifically when using
  // 条文ジャンプ, not when scrolling by hand. Root cause was a window-level
  // scroll (the shell was `min-h-screen` and the viewer's hardcoded
  // `h-[calc(100vh-3rem)]` ignored the tab bar, so the body grew past the
  // viewport). `scrollIntoView` then moved the WINDOW, sliding header+tabs
  // away. Manual scroll only moved the inner region, so it never lost them.
  // Fix: a fixed-height shell (`h-screen overflow-hidden`) where only the
  // inner region scrolls.
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    state.tabs = [
      { lawId: REAL_KAISHA_LAW_ID, title: '会社法' },
      { lawId: REAL_KENPO_LAW_ID, title: '日本国憲法' },
    ];
    await installApiMocks(page, state);
  });

  test('jumping to a late article keeps header + tabs in view; window never scrolls', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();
    await expect(page.getByTestId('law-tabs-button')).toBeInViewport();

    // Drive the real numpad: 第99条 → 移動.
    await page.getByTestId('anchor-jump-button').click();
    const pad = page.getByTestId('keypad');
    await pad.getByRole('button', { name: '9', exact: true }).click();
    await pad.getByRole('button', { name: '9', exact: true }).click();
    await page.getByTestId('enter-btn').click();

    // Inner scroller actually moved...
    const innerTop = await page
      .locator('section.flex-1.overflow-y-auto')
      .evaluate((el) => el.scrollTop);
    expect(innerTop).toBeGreaterThan(100);

    // ...but the chrome stayed put and the window never scrolled.
    await expect(page.getByTestId('law-tabs-button')).toBeInViewport();
    await expect(page.locator('header')).toBeInViewport();
    const win = await page.evaluate(() => ({
      y: window.scrollY,
      overflow:
        document.documentElement.scrollHeight -
        document.documentElement.clientHeight,
    }));
    expect(win.y).toBe(0);
    expect(win.overflow).toBeLessThanOrEqual(1);
  });
});

test.describe('Floating law actions', () => {
  test.beforeEach(async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
  });

  test('help is bottom-left; jump and search are bottom-right', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    const helpButton = page.getByTestId('shortcut-help-button');
    await expect(helpButton).toBeVisible();
    const help = await helpButton.boundingBox();
    const jump = await page.getByTestId('anchor-jump-button').boundingBox();
    const search = await page.getByTestId('in-law-search-button').boundingBox();
    const lawBody = await page.locator('.law-body').boundingBox();
    if (!help || !jump || !search || !lawBody) throw new Error('floating button missing');

    // Search is left of jump, both icons sit on the same row at bottom-right.
    expect(search.x).toBeLessThan(jump.x);
    expect(Math.abs(search.y - jump.y)).toBeLessThan(4);
    expect(jump.x).toBeGreaterThan(PHONE.width / 2);
    expect(search.x).toBeGreaterThan(PHONE.width / 2);

    // On phone there is no gutter; help sits at the viewport's left edge.
    expect(Math.abs(help.x - (lawBody.x + 16))).toBeLessThanOrEqual(2);
    expect(help.y).toBeGreaterThan(PHONE.height * 0.7);
    expect(jump.y).toBeGreaterThan(PHONE.height * 0.5);
  });

  test('help stays in the left gutter, clear of the text column, on wide screens', async ({ page }) => {
    await page.setViewportSize({ width: 1280, height: 900 });
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    const helpButton = page.getByTestId('shortcut-help-button');
    const help = await helpButton.boundingBox();
    if (!help) throw new Error('help button missing');
    const textLeft = await page.locator('.law-body').evaluate((el) => {
      const rect = el.getBoundingClientRect();
      return rect.left + Number.parseFloat(getComputedStyle(el).paddingLeft);
    });

    expect(help.x + help.width).toBeLessThanOrEqual(textLeft - 8);
  });

  test('help never sits over the TOC sidebar at tablet widths', async ({ page }) => {
    await page.setViewportSize({ width: 820, height: 900 });
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    const help = await page.getByTestId('shortcut-help-button').boundingBox();
    const sidebar = await page.locator('aside').first().boundingBox();
    if (!help || !sidebar) throw new Error('help button or sidebar missing');

    expect(help.x).toBeGreaterThanOrEqual(sidebar.x + sidebar.width);
  });
});
