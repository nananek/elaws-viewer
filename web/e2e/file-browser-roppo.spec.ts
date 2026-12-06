import { expect, test, type Page } from '@playwright/test';
import {
  LAW_ID, REAL_MINPO_LAW_ID, buildLawBody, createMockState, installApiMocks,
} from './fixtures.js';

const PHONE = { width: 390, height: 844 };
const API = { 'content-type': 'application/json' };

const OFFICIAL_SET = {
  uuid: 'set-shihou',
  slug: 'shihou',
  name: '司法試験六法',
  builtin: true,
  readOnly: true,
  order: 0,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  groups: [
    {
      uuid: 'group-constitution',
      title: '憲法',
      order: 0,
      items: [{ uuid: 'item-kenpo', lawTitle: '日本国憲法', order: 0 }],
    },
    {
      uuid: 'group-civil',
      title: '民法',
      order: 1,
      items: [{ uuid: 'item-minpo', lawTitle: '民法', order: 0 }],
    },
  ],
};

const CUSTOM_SET = {
  uuid: 'set-custom',
  slug: '',
  name: '税法六法',
  builtin: false,
  readOnly: false,
  order: 1,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  groups: [
    {
      uuid: 'group-custom',
      title: '自分のまとめ',
      order: 0,
      items: [{ uuid: 'item-custom', lawTitle: 'テスト法', order: 0 }],
    },
  ],
};

/** Override the default fixtures' single custom set with a richer library. */
async function installRoppoSets(page: Page): Promise<void> {
  await page.route('**/api/roppo-sets**', (route) => {
    const url = new URL(route.request().url());
    const method = route.request().method();
    if (method === 'GET') {
      return route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ count: 2, sets: [OFFICIAL_SET, CUSTOM_SET] }),
      });
    }
    if (url.pathname.endsWith('/ensure')) {
      return route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ count: 2, sets: [OFFICIAL_SET, CUSTOM_SET] }),
      });
    }
    if (method === 'PUT') {
      return route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ set: { ...CUSTOM_SET, name: '保存済み' } }),
      });
    }
    if (method === 'POST') {
      return route.fulfill({
        status: 201,
        headers: API,
        body: JSON.stringify({ set: { ...CUSTOM_SET, uuid: 'set-new', name: '新規セット' } }),
      });
    }
    if (method === 'DELETE') {
      return route.fulfill({ status: 200, headers: API, body: JSON.stringify({ ok: true }) });
    }
    return route.fulfill({ status: 404, headers: API, body: JSON.stringify({ error: 'not found' }) });
  });
}

test.describe('File browser — 六法セット', () => {
  test.beforeEach(async ({ page }) => {
    await installApiMocks(page, createMockState());
    await installRoppoSets(page);
  });

  test('official sets are browsable but expose no edit controls', async ({ page }) => {
    await page.goto('/');
    await expect(page.getByTestId('file-browser')).toBeVisible();

    await page.getByTestId('roppo-set-shihou').click();

    const main = page.getByTestId('file-browser-content');
    await expect(main.getByText('公式セット（読み取り専用）')).toBeVisible();
    await expect(main.getByRole('button', { name: '編集' })).toHaveCount(0);
    await expect(main.getByRole('button', { name: '新規フォルダ' })).toHaveCount(0);
    await expect(main.getByRole('button', { name: '法令を追加' })).toHaveCount(0);

    await main.getByRole('button', { name: /憲法/ }).last().click();
    await expect(main.getByRole('button', { name: /日本国憲法 未取得/ })).toBeVisible();
  });

  test('official set badge shows 自動最新 even when an older revision is listed first', async ({ page }) => {
    const base = {
      lawNum: '明治二十九年法律第八十九号',
      lawTitle: '民法',
      lawEdition: '',
      mishikoLawNum: '',
      filepath: '/',
      order: 0,
      title: '',
      isDeleted: false,
      addedDate: '2026-01-01T00:00:00Z',
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
    };
    await page.route('**/api/laws', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({
          count: 2,
          // The old revision comes first, as it did on the live server.
          laws: [
            { ...base, uuid: 'minpo-old', filename: '129AC0000000089_20260401_506AC0000000033' },
            { ...base, uuid: 'minpo-current', filename: '129AC0000000089_20260624_508AC0000000045' },
          ],
        }),
      }),
    );

    await page.goto('/');
    await page.getByTestId('roppo-set-shihou').click();
    const main = page.getByTestId('file-browser-content');
    await main.getByRole('button', { name: /民法/ }).last().click();

    await expect(main.locator('[data-revision-status="auto"]')).toHaveText('自動最新');
    await expect(main.locator('[data-revision-status="past"]')).toHaveCount(0);
  });

  test('last selected set is restored after reload', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('roppo-set-shihou').click();
    const main = page.getByTestId('file-browser-content');
    await expect(main.getByText('公式セット（読み取り専用）')).toBeVisible();

    await page.reload();
    await expect(page.getByTestId('file-browser')).toBeVisible();
    await expect(page.getByTestId('file-browser-content').getByText('公式セット（読み取り専用）'))
      .toBeVisible();
  });

  test('choosing a set in the tab sheet switches the file browser', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('law-tabs-button').click();
    const tabs = page.getByTestId('roppo-set-modal');
    await expect(tabs).toBeVisible();
    await tabs.getByTestId('roppo-tab-set-set-custom').click();
    await page.locator('body').press('Escape');
    await expect(page.getByTestId('file-browser-content')).toContainText('自分のまとめ');
  });

  test('toggling a group does not recenter the current law', async ({ page }) => {
    await page.addInitScript(() => {
      const w = window as Window & { __scrollIntoViewCalls?: number };
      w.__scrollIntoViewCalls = 0;
      const original = Element.prototype.scrollIntoView;
      Element.prototype.scrollIntoView = function (arg?: boolean | ScrollIntoViewOptions) {
        w.__scrollIntoViewCalls = (w.__scrollIntoViewCalls ?? 0) + 1;
        return original.call(this, arg);
      };
    });

    await page.goto(`/law/${REAL_MINPO_LAW_ID}`);
    await page.getByTestId('law-tabs-button').click();
    const modal = page.getByTestId('roppo-set-modal');
    await modal.getByTestId('roppo-tab-set-shihou').click();

    const group = (title: string) =>
      modal.getByTestId('roppo-tab-group').filter({ hasText: title });
    await expect(group('民法')).toBeVisible();
    await expect(modal.locator('[data-active="1"]').last()).toBeVisible();
    await page.waitForTimeout(200);

    const callsAfterOpen = await page.evaluate(
      () => (window as Window & { __scrollIntoViewCalls?: number }).__scrollIntoViewCalls ?? 0,
    );
    expect(callsAfterOpen).toBeGreaterThan(0);

    await group('憲法').click();
    await page.waitForTimeout(200);
    expect(
      await page.evaluate(
        () => (window as Window & { __scrollIntoViewCalls?: number }).__scrollIntoViewCalls ?? 0,
      ),
    ).toBe(callsAfterOpen);

    await group('憲法').click();
    await page.waitForTimeout(200);
    expect(
      await page.evaluate(
        () => (window as Window & { __scrollIntoViewCalls?: number }).__scrollIntoViewCalls ?? 0,
      ),
    ).toBe(callsAfterOpen);
  });

  test('custom set can be renamed and receive a new group', async ({ page }) => {
    await page.goto('/');
    await page.getByTestId('roppo-set-set-custom').click();

    await page.getByRole('button', { name: '編集' }).click();
    const modal = page.getByTestId('roppo-set-editor');
    await expect(modal).toBeVisible();

    await modal.getByLabel('セット名').fill('マイ六法 改');
    await modal.getByRole('button', { name: 'グループを追加' }).click();
    await modal.getByLabel('グループ名').last().fill('税法');

    const saved = page.waitForRequest(
      (r) => r.url().includes('/api/roppo-sets/set-custom') && r.method() === 'PUT',
    );
    await modal.getByRole('button', { name: '保存' }).click();
    const body = (await saved).postDataJSON() as {
      name: string;
      groups: Array<{ title: string }>;
    };
    expect(body.name).toBe('マイ六法 改');
    expect(body.groups.map((g) => g.title)).toContain('税法');
    await expect(modal).toBeHidden();
  });

  test('search defaults to the current set and can open an e-Gov hit temporarily', async ({ page }) => {
    await page.route('**/api/laws/search**', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({
          total_count: 1,
          count: 1,
          next_offset: 0,
          laws: [
            {
              law_info: { law_id: 'REMOTE1', law_num: '令和八年法律第一号' },
              revision_info: {
                law_title: 'リモート法',
                law_revision_id: 'REMOTE1_REV',
                amendment_enforcement_date: '2026-04-01',
              },
            },
          ],
        }),
      }),
    );
    await page.route('**/api/laws/REMOTE1/download**', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({
          lawId: 'REMOTE1',
          lawNum: '令和八年法律第一号',
          lawTitle: 'リモート法',
          nodes: 2,
          uuid: '',
          temporary: true,
        }),
      }),
    );
    await page.route('**/api/laws/REMOTE1/body', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ ...buildLawBody(), lawId: 'REMOTE1', lawTitle: 'リモート法' }),
      }),
    );

    await page.goto('/');
    await page.getByTestId('roppo-set-shihou').click();
    await page.locator('body').press('?');
    const modal = page.getByTestId('global-search-modal');
    await expect(modal).toBeVisible();

    await modal.getByTestId('global-search-input').fill('日本国憲法');
    await expect(modal.getByTestId('hit-set')).toContainText('日本国憲法');
    await expect(modal.getByTestId('hit-set')).toContainText('未取得');

    await modal.getByTestId('search-scope-all').click();
    await modal.getByTestId('global-search-input').fill('リモート');
    const remoteHit = modal.getByTestId('hit-remote');
    await expect(remoteHit).toContainText('リモート法');

    const download = page.waitForRequest(
      (r) => r.url().includes('/api/laws/REMOTE1/download') && r.method() === 'POST',
    );
    await modal.getByTestId('hit-remote-temporary').click();
    expect((await download).url()).toContain('temporary=1');
    await expect(page).toHaveURL(/\/law\/REMOTE1$/);

    await page.getByTestId('law-tabs-button').click();
    const tabs = page.getByTestId('roppo-set-modal');
    await expect(tabs.locator('[data-tab-law-id="REMOTE1"]')).toBeVisible();
    await expect(tabs.locator('[data-tab-law-id="REMOTE1"]')).toContainText('リモート法');
  });

  test('マイセレクト六法 is the library and all rows show 自動最新', async ({ page }) => {
    const base = {
      lawNum: '明治二十九年法律第八十九号',
      lawTitle: '民法',
      lawEdition: '',
      mishikoLawNum: '',
      filepath: '/',
      order: 0,
      title: '',
      isDeleted: false,
      addedDate: '2026-01-01T00:00:00Z',
      createdAt: '2026-01-01T00:00:00Z',
      updatedAt: '2026-01-01T00:00:00Z',
    };
    await page.route('**/api/laws', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({
          count: 2,
          laws: [
            { ...base, uuid: 'law-old', filename: '129AC0000000089_20200401_old', autoLatest: true },
            { ...base, uuid: 'law-new', filename: '129AC0000000089_20260401_new', autoLatest: true },
          ],
        }),
      }),
    );
    await page.route('**/api/folders', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ count: 0, folders: [] }),
      }),
    );

    await page.goto('/');
    await expect(page.getByTestId('file-browser')).toBeVisible();
    await expect(page.getByText('マイセレクト六法').first()).toBeVisible();
    await expect(page.getByText('ライブラリ')).toHaveCount(0);

    const rows = page.getByTestId('folder-tree-law').filter({ hasText: '民法' });
    await expect(rows).toHaveCount(2);
    await expect(page.getByText('自動最新')).toHaveCount(2);
    await expect(page.getByText('過去法')).toHaveCount(0);
  });

  test('last opened law is offered as 前回の続き and can be cleared', async ({ page }) => {
    await page.goto(`/law/${LAW_ID}`);
    await expect(page.locator('[data-anchor="条1/頭"]')).toBeVisible();

    await page.goto('/');
    await expect(page.getByText('前回の続き')).toBeVisible();
    await expect(page.getByText('テスト法')).toBeVisible();

    await page.getByRole('link', { name: 'テスト法' }).click();
    await expect(page).toHaveURL(new RegExp(`/law/${LAW_ID}$`));

    await page.goto('/');
    await page.getByRole('button', { name: '前回の続きを消去' }).click();
    await expect(page.getByText('前回の続き')).toHaveCount(0);
  });

  test('tab sheet can search law names and escalate to e-Gov search', async ({ page }) => {
    await page.route('**/api/laws/search**', (route) =>
      route.fulfill({
        status: 200,
        headers: API,
        body: JSON.stringify({ total_count: 0, count: 0, next_offset: 0, laws: [] }),
      }),
    );
    await page.goto('/');
    await page.getByTestId('law-tabs-button').click();
    const modal = page.getByTestId('roppo-set-modal');
    await expect(modal).toBeVisible();

    await modal.getByTestId('roppo-tab-set-shihou').click();
    await modal.getByTestId('roppo-set-search').fill('日本国憲法');
    await expect(modal).toContainText('セット内の法令');
    await expect(modal).toContainText('日本国憲法');

    await modal.getByTestId('roppo-search-all').click();
    await expect(modal).toBeHidden();
    const search = page.getByTestId('global-search-modal');
    await expect(search).toBeVisible();
    await expect(search.getByTestId('global-search-input')).toHaveValue('日本国憲法');
    await expect(search.getByTestId('global-search-input')).toHaveAttribute(
      'placeholder',
      /e-Gov から検索/,
    );
  });

  test('mobile sidebar drawer opens, selects a set, and closes', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await page.goto('/');

    const sidebar = page.getByTestId('file-browser-sidebar');
    await expect(sidebar).toHaveAttribute('data-open', '0');
    await page.getByTestId('file-browser-sidebar-toggle').click();
    await expect(sidebar).toHaveAttribute('data-open', '1');

    await page.getByTestId('roppo-set-shihou').click();
    await expect(sidebar).toHaveAttribute('data-open', '0');
    await expect(page.getByText('公式セット（読み取り専用）')).toBeVisible();
  });
});
