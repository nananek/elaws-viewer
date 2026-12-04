import { expect, test } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  REAL_KAISHA_LAW_ID,
  REAL_KENPO_LAW_ID,
  createMockState,
  installApiMocks,
} from './fixtures.js';

/**
 * e-Gov の HTML とビューアの HTML を、条文の行構造
 * （字下げレベル + 行テキスト）に正規化して比較する。
 *
 * 本文中の括弧書きだけはビューア側でグレー・小さめに装飾するが、
 * これは見た目の差分であり行構造には影響しないため比較対象外。
 *
 * e-Gov の HTML は 2026-12-05 時点の laws.e-gov.go.jp のスナップショット。
 * 憲法は article、会社法は section.Article という別々のマークアップだが、
 * どちらも「条文番号 + 第1項が同じ行」「第2項以降は番号付きの行」
 * 「号は2em、号の細分は3em」という同じ構造を持つ。
 */

const __dirname = dirname(fileURLToPath(import.meta.url));
const EGOV_KENPO = readFileSync(
  resolve(__dirname, 'fixtures', 'egov-kenpo-articles.html'),
  'utf8',
);
const EGOV_KAISHA = readFileSync(
  resolve(__dirname, 'fixtures', 'egov-kaisha-articles.html'),
  'utf8',
);

interface StructuralLine {
  level: number;
  text: string;
}

/**
 * e-Gov 側の行要素。会社法（_div_*）と憲法（article/paragraph/item）の
 * 両方のマークアップを同じ扱いにする。入れ子になった行要素
 * （憲法の paragraph 内の item など）は、親の行テキストから取り除く。
 */
async function egovStructure(page: import('@playwright/test').Page, html: string) {
  return page.evaluate((source) => {
    const lineSelector = [
      '._div_ArticleCaption',
      '._div_ArticleTitle',
      '._div_ParagraphSentence',
      '._div_ItemSentence',
      '._div_Subitem1Sentence',
      '._div_Subitem2Sentence',
      '._div_Subitem3Sentence',
      '.articleheading',
      '.paragraph',
      '.item',
      '.subitem',
      '.subitem1',
    ].join(',');

    function levelOf(el: Element): number {
      const c = el.classList;
      if (
        c.contains('_div_ArticleCaption') ||
        c.contains('_div_ArticleTitle') ||
        c.contains('_div_ParagraphSentence') ||
        c.contains('articleheading') ||
        c.contains('paragraph')
      ) {
        return 1;
      }
      if (c.contains('_div_ItemSentence') || c.contains('item')) return 2;
      if (c.contains('_div_Subitem1Sentence') || c.contains('subitem') || c.contains('subitem1')) {
        return 3;
      }
      if (c.contains('_div_Subitem2Sentence')) return 4;
      if (c.contains('_div_Subitem3Sentence')) return 5;
      return 1;
    }

    const root = document.createElement('div');
    root.innerHTML = source;
    const articles = Array.from(root.querySelectorAll('article.article, section.Article'));

    return articles.map((article) => {
      const lines: StructuralLine[] = [];
      for (const el of Array.from(article.querySelectorAll(lineSelector))) {
        const clone = el.cloneNode(true) as Element;
        clone.querySelectorAll(lineSelector).forEach((nested) => nested.remove());
        const text = (clone.textContent ?? '').replace(/[\s\u3000]+/g, ' ').trim();
        if (text) lines.push({ level: levelOf(el), text });
      }
      return lines;
    });
  }, html);
}

/**
 * ビューア側の行要素。article 単位で、caption / 条文番号+第1項 /
 * 第2項以降 / 号（入れ子の深さを含む）を同じ表現に落とす。
 */
async function viewerStructure(page: import('@playwright/test').Page) {
  return page.evaluate(() => {
    const lineSelector =
      '.law-article-caption, .law-article-line, .law-paragraph-line, .law-item-line';
    return Array.from(document.querySelectorAll('.law-article')).map((article) => {
      const lines: StructuralLine[] = [];
      for (const el of Array.from(article.querySelectorAll(lineSelector))) {
        const item = el.closest('.law-item');
        const depth = item ? Number(item.getAttribute('data-depth') ?? '0') : 0;
        const level = el.classList.contains('law-item-line') ? 2 + depth : 1;
        const text = (el.textContent ?? '').replace(/[\s\u3000]+/g, ' ').trim();
        if (text) lines.push({ level, text });
      }
      return lines;
    });
  });
}

test.describe('e-Gov HTML とビューアの条文構造', () => {
  test('憲法: 全条文の行構造が e-Gov と一致する', async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await page.waitForSelector('.law-article');

    const egov = await egovStructure(page, EGOV_KENPO);
    const viewer = await viewerStructure(page);

    expect(viewer).toHaveLength(egov.length);
    expect(viewer).toEqual(egov);
  });

  test('憲法: 目次から遠い条文へジャンプできる', async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
    await page.goto(`/law/${REAL_KENPO_LAW_ID}`);
    await page.waitForSelector('.law-article');

    await page
      .locator('nav[aria-label="目次"]')
      .getByRole('button', { name: '第百条', exact: true })
      .click();
    await expect(page.locator('[data-anchor="条100"]')).toBeVisible();
  });

  test('会社法: 第1条・第2条の号/細分を含む行構造が e-Gov と一致する', async ({ page }) => {
    const state = createMockState();
    await installApiMocks(page, state);
    await page.goto(`/law/${REAL_KAISHA_LAW_ID}`);
    await page.waitForSelector('.law-article');

    const egov = await egovStructure(page, EGOV_KAISHA);
    const viewer = await viewerStructure(page);

    expect(viewer).toHaveLength(egov.length);
    expect(viewer).toEqual(egov);
  });
});
