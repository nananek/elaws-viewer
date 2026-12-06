import { expect, test } from '@playwright/test';
import { createMockState, installApiMocks } from './fixtures.js';

const LAW_ID = '129AC0000000089';
const LAW_NUM = '明治二十九年法律第八十九号';
const current = `${LAW_ID}_20260624_508AC0000000045`;
const past = `${LAW_ID}_20260401_506AC0000000033`;
const future = `${LAW_ID}_20300101_509AC0000000001`;

const downloaded = (filename: string) => ({
  uuid: filename,
  lawTitle: '民法',
  lawNum: LAW_NUM,
  filename,
  lawEdition: '',
  mishikoLawNum: '',
  filepath: '/',
  order: 0,
  title: '',
  isDeleted: false,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
});

const revision = (filename: string, date: string, status: string) => ({
  law_info: { law_id: LAW_ID, law_num: LAW_NUM },
  revision_info: {
    law_title: '民法',
    law_revision_id: filename,
    amendment_enforcement_date: date,
    current_revision_status: status,
  },
});

function customSet(lawId: string | null, autoLatest: boolean) {
  return {
    uuid: 'set-custom',
    slug: '',
    name: '自作六法',
    builtin: false,
    readOnly: false,
    order: 1,
    createdAt: '2026-01-01T00:00:00Z',
    updatedAt: '2026-01-01T00:00:00Z',
    groups: [
      {
        uuid: 'group-civil',
        title: '民法',
        order: 0,
        items: [{
          uuid: 'item-minpo',
          lawTitle: '民法',
          lawId: lawId ?? undefined,
          autoLatest,
          order: 0,
        }],
      },
    ],
  };
}

test.describe('セット項目の版選択と自動最新', () => {
  test.beforeEach(async ({ page }) => {
    await installApiMocks(page, createMockState());
    let set = customSet(past, false);

    await page.route('**/api/laws', (route) =>
      route.fulfill({
        status: 200,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ count: 2, laws: [downloaded(past), downloaded(current)] }),
      }),
    );
    for (const filename of [current, past]) {
      await page.route(`**/api/laws/${encodeURIComponent(filename)}/body`, (route) =>
        route.fulfill({
          status: 200,
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({
            lawId: filename,
            lawNum: LAW_NUM,
            lawTitle: '民法',
            enforcementDate: filename === current ? '2026-06-24' : '2026-04-01',
            nodes: [{ anchor: '条1/頭', row: 1, kind: 'articleTitle', text: '第一条' }],
          }),
        }),
      );
    }
    await page.route('**/api/laws/search**', (route) =>
      route.fulfill({
        status: 200,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          total_count: 1,
          count: 1,
          next_offset: 0,
          laws: [revision(current, '2026-06-24', 'CurrentEnforced')],
        }),
      }),
    );
    await page.route(`**/api/law-revisions/${LAW_ID}`, (route) =>
      route.fulfill({
        status: 200,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          total_count: 3,
          count: 3,
          next_offset: 0,
          laws: [
            revision(future, '2030-01-01', 'UnEnforced'),
            revision(current, '2026-06-24', 'CurrentEnforced'),
            revision(past, '2026-04-01', 'PreviousEnforced'),
          ],
        }),
      }),
    );

    await page.route('**/api/roppo-sets**', async (route) => {
      const request = route.request();
      if (request.method() === 'GET' || request.url().endsWith('/ensure')) {
        return route.fulfill({
          status: 200,
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ count: 1, sets: [set] }),
        });
      }
      if (request.method() === 'PUT') {
        const body = request.postDataJSON() as {
          name: string;
          groups: Array<{ title: string; items: Array<{ lawTitle: string; lawId?: string | null; autoLatest?: boolean }> }>;
        };
        set = {
          ...set,
          name: body.name,
          groups: body.groups.map((group, gi) => ({
            uuid: `group-${gi}`,
            title: group.title,
            order: gi,
            items: group.items.map((item, ii) => ({
              uuid: `item-${gi}-${ii}`,
              lawTitle: item.lawTitle,
              lawId: item.lawId ?? undefined,
              autoLatest: item.autoLatest ?? false,
              order: ii,
            })),
          })),
        };
        return route.fulfill({
          status: 200,
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ set }),
        });
      }
      return route.fulfill({ status: 404, headers: { 'content-type': 'application/json' }, body: '{}' });
    });
  });

  async function openCustomSet(page: import('@playwright/test').Page) {
    await page.goto('/');
    await page.getByTestId('roppo-set-set-custom').click();
    const main = page.getByTestId('file-browser-content');
    await main.getByRole('button', { name: /民法/ }).last().click();
    return main;
  }

  test('長押しで版を選べる。自動最新にするとバッジも自動最新になる', async ({ page }) => {
    const main = await openCustomSet(page);
    const row = main.getByTestId('set-item-revisions').locator('..');
    await expect(main.locator('[data-revision-status="past"]')).toBeVisible();

    // Long-press / right-click path; the version picker opens.
    await row.dispatchEvent('contextmenu');
    const modal = page.getByTestId('law-revisions-modal');
    await expect(modal).toBeVisible();
    await expect(modal.getByTestId('law-revision-auto')).toContainText('自動最新');

    let savedBody: { groups: Array<{ items: Array<{ lawId?: string | null; autoLatest?: boolean }> }> } | null = null;
    page.on('request', (request) => {
      if (request.url().endsWith('/api/roppo-sets/set-custom') && request.method() === 'PUT') {
        savedBody = request.postDataJSON();
      }
    });
    await modal.getByRole('button', { name: 'この設定にする' }).click();
    await expect(page).toHaveURL(new RegExp(`/law/${current}`));
    await expect(page.getByTestId('revision-status-badge')).toHaveText('現行最新(自動)');
    expect(savedBody?.groups[0]?.items[0]?.autoLatest).toBe(true);
    expect(savedBody?.groups[0]?.items[0]?.lawId ?? null).toBeNull();

    const mainAfterAuto = await openCustomSet(page);
    await expect(mainAfterAuto.locator('[data-revision-status="auto"]')).toHaveText('自動最新');

    // Choose the past revision from the history; the item is pinned to it.
    await mainAfterAuto.getByTestId('set-item-revisions').click();
    const modal2 = page.getByTestId('law-revisions-modal');
    await modal2.getByTestId('law-revision-row').filter({ hasText: '2026-04-01' })
      .getByRole('button', { name: '開く' }).click();
    await expect(page).toHaveURL(new RegExp(`/law/${past}$`));
    await expect(page.getByTestId('revision-status-badge')).toHaveText('過去法');
    await expect(page.getByTestId('revision-status-badge')).not.toContainText('自動');

    const mainAfterPin = await openCustomSet(page);
    await expect(mainAfterPin.locator('[data-revision-status="past"]')).toHaveText('過去法');
  });
});
