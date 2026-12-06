import { expect, test } from '@playwright/test';
import { LAW_ID, LAW_NUM, LAW_TITLE, createMockState, installApiMocks } from './fixtures.js';

const current = `${LAW_ID}_20260401_current`;
const past = `${LAW_ID}_20200101_past`;
const future = `${LAW_ID}_20300101_future`;

const law = (filename: string) => ({
  uuid: filename,
  lawTitle: LAW_TITLE,
  lawNum: LAW_NUM,
  filename,
  lawEdition: '',
  mishikoLawNum: '',
  filepath: '/',
  order: 50,
  title: '',
  isDeleted: false,
  createdAt: '2026-01-01T00:00:00.000Z',
  updatedAt: '2026-01-01T00:00:00.000Z',
});

const revision = (
  filename: string,
  date: string,
  status: string,
) => ({
  law_info: { law_id: LAW_ID, law_num: LAW_NUM },
  revision_info: {
    law_title: LAW_TITLE,
    law_revision_id: filename,
    amendment_enforcement_date: date,
    current_revision_status: status,
  },
});

test.describe('改正履歴・版管理', () => {
  test.beforeEach(async ({ page }) => {
    await installApiMocks(page, createMockState());

    await page.route('**/api/laws', (route) =>
      route.fulfill({
        status: 200,
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ count: 2, laws: [law(current), law(past)] }),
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
            lawTitle: LAW_TITLE,
            enforcementDate: filename === current ? '2026-04-01' : '2020-01-01',
            nodes: [{ anchor: '条1/頭', row: 1, kind: 'articleTitle', text: '第一条' }],
          }),
        }),
      );
    }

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
            revision(current, '2026-04-01', 'CurrentEnforced'),
            revision(past, '2020-01-01', 'PreviousEnforced'),
          ],
        }),
      }),
    );
  });

  test('e-Gov の現行・過去・未施行を一覧し、取得済みの版を開ける', async ({ page }) => {
    await page.goto(`/law/${current}`);
    await expect(page.getByTestId('revision-status-badge')).toHaveAttribute(
      'data-revision-status',
      'current',
    );

    await page.getByTestId('law-revisions-button').click();
    const modal = page.getByTestId('law-revisions-modal');
    await expect(modal).toBeVisible();

    const rows = modal.getByTestId('law-revision-row');
    await expect(rows).toHaveCount(3);
    await expect(rows.filter({ hasText: '2026-04-01' })).toContainText('現行最新');
    await expect(rows.filter({ hasText: '2020-01-01' })).toContainText('過去法');
    await expect(rows.filter({ hasText: '2030-01-01' })).toContainText('未施行');

    const pastRow = rows.filter({ hasText: '2020-01-01' });
    await pastRow.getByRole('button', { name: '開く' }).click();
    await expect(page).toHaveURL(new RegExp(`/law/${past}$`));
  });
});
