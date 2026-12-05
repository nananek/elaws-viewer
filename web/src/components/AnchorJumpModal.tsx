import { useEffect, useMemo, useState } from 'react';
import type { LawBody } from '@elaws/shared/types';
import { buildCompoundAnchor } from '@elaws/shared/anchor';
import {
  buildLawIndex,
  hasItemsForParagraph,
  hasMultipleParagraphs,
  hasParagraphs,
  hasSubArticle,
} from './anchorStructure.js';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

type FieldKey = 'article' | 'of' | 'paragraph' | 'item';
const FIELD_LABEL: Record<FieldKey, string> = {
  article: '条',
  of: 'の',
  paragraph: '項',
  item: '号',
};
const PREV: Record<FieldKey, FieldKey | null> = {
  article: null,
  of: 'article',
  paragraph: 'of',
  item: 'paragraph',
};
const FIELDS: FieldKey[] = ['article', 'of', 'paragraph', 'item'];
const DIGIT_BTNS: Array<{ d: string; cls: string }> = [
  { d: '7', cls: 'col-start-1 row-start-2' },
  { d: '8', cls: 'col-start-2 row-start-2' },
  { d: '9', cls: 'col-start-3 row-start-2' },
  { d: '4', cls: 'col-start-1 row-start-3' },
  { d: '5', cls: 'col-start-2 row-start-3' },
  { d: '6', cls: 'col-start-3 row-start-3' },
  { d: '1', cls: 'col-start-1 row-start-4' },
  { d: '2', cls: 'col-start-2 row-start-4' },
  { d: '3', cls: 'col-start-3 row-start-4' },
];

interface Props {
  body: LawBody;
  onClose: () => void;
  onJump: (anchor: string) => void;
}

/**
 * 条文番号ジャンプ。
 *
 * 「条」「の」「項」「号」のボタンで入力する欄を選ぶ。押せる欄は黒、
 * 押せない欄はグレーで表示する。`899条2項` と `899条の2 2項` の
 * どちらも、項を直接選ぶか「の」を選ぶかで入力できる。
 */
export function AnchorJumpModal({ body, onClose, onJump }: Props) {
  const index = useMemo(() => buildLawIndex(body), [body]);
  const [vals, setVals] = useState<Record<FieldKey, string>>({
    article: '',
    of: '',
    paragraph: '',
    item: '',
  });
  const [active, setActive] = useState<FieldKey>('article');

  function articleKey(): string | null {
    const n = parseInt(vals.article, 10);
    if (!Number.isFinite(n)) return null;
    const m = vals.of ? parseInt(vals.of, 10) : null;
    return m != null && Number.isFinite(m) ? `${n}_${m}` : `${n}`;
  }

  function fieldEnabled(field: FieldKey): boolean {
    if (field === 'article') return true;
    const n = parseInt(vals.article, 10);
    if (!Number.isFinite(n)) return false;
    const ak = articleKey();
    if (!ak) return false;
    if (field === 'of') return hasSubArticle(index, n);
    if (field === 'paragraph') return hasParagraphs(index, ak);
    const p = parseInt(vals.paragraph, 10);
    return Number.isFinite(p) && hasItemsForParagraph(index, ak, p);
  }

  function selectField(field: FieldKey) {
    if (fieldEnabled(field)) setActive(field);
  }

  const articleNumber = parseInt(vals.article, 10);
  const currentArticleKey = articleKey();
  const currentParagraph = parseInt(vals.paragraph, 10);

  const plusEnabled =
    Number.isFinite(articleNumber) && hasSubArticle(index, articleNumber);

  const dotTarget =
    !Number.isFinite(articleNumber) || !currentArticleKey
      ? null
      : active === 'article' || active === 'of'
        ? active === 'of' && !vals.of
          ? null
          : hasParagraphs(index, currentArticleKey)
            ? ('paragraph' as const)
            : null
        : active === 'paragraph'
          ? Number.isFinite(currentParagraph) &&
            hasItemsForParagraph(index, currentArticleKey, currentParagraph)
            ? ('item' as const)
            : null
          : null;
  const dotEnabled = dotTarget != null;
  const dotLabel = dotTarget === 'paragraph' ? '項' : dotTarget === 'item' ? '号' : '—';

  /** `.` = 条 → 項 → 号 の区切り。`+` = 条の枝番（の）。 */
  function advanceDot() {
    if (dotTarget) setActive(dotTarget);
  }

  function advancePlus() {
    if (plusEnabled) setActive('of');
  }

  function appendDigit(d: string) {
    setVals((prev) => {
      if (prev[active].length >= 4) return prev;
      return { ...prev, [active]: prev[active] + d };
    });
  }

  function backspace() {
    if (vals[active].length > 0) {
      setVals((prev) => ({ ...prev, [active]: prev[active].slice(0, -1) }));
    } else {
      const prev = PREV[active];
      if (prev) setActive(prev);
    }
  }

  function submit() {
    const article = parseInt(vals.article, 10);
    if (!Number.isFinite(article)) return;
    const anchor = buildCompoundAnchor({
      article,
      of: vals.of ? parseInt(vals.of, 10) : null,
      paragraph: vals.paragraph ? parseInt(vals.paragraph, 10) : null,
      item: vals.item ? parseInt(vals.item, 10) : null,
    });
    onJump(anchor);
    onClose();
  }

  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      // Block ALL keys from leaking to global shortcuts (e.g. `/` law search).
      e.stopPropagation();
      if (e.key === 'Escape') {
        e.preventDefault();
        onClose();
        return;
      }
      if (e.key === 'Enter') {
        e.preventDefault();
        submit();
        return;
      }
      if (e.key === 'Backspace') {
        e.preventDefault();
        backspace();
        return;
      }
      if (e.key === '.') {
        e.preventDefault();
        advanceDot();
        return;
      }
      if (e.key === '+') {
        e.preventDefault();
        advancePlus();
        return;
      }
      if (/^[0-9]$/.test(e.key)) {
        e.preventDefault();
        appendDigit(e.key);
      }
    }
    window.addEventListener('keydown', onKey, { capture: true });
    return () =>
      window.removeEventListener('keydown', onKey, {
        capture: true,
      } as EventListenerOptions);
  });

  const moveEnabled = Number.isFinite(parseInt(vals.article, 10));

  return (
    <Modal open onClose={onClose} label="条文番号ジャンプ" testId="anchor-jump-modal" className="max-w-sm">
      <div className="space-y-3 p-4">
        <div className="flex items-center">
          <span className="text-sm font-semibold text-muted">条文ジャンプ</span>
          <button
            type="button"
            onClick={onClose}
            className="ml-auto grid h-11 w-11 place-items-center rounded-md text-muted hover:bg-surface hover:text-ink"
            aria-label="閉じる"
          >
            <Icon name="close" size={18} />
          </button>
        </div>

        <div
          className="min-h-[2.5rem] py-2 text-center text-xl font-semibold text-ink"
          data-testid="natural-label"
        >
          {renderNaturalLabel(vals, active)}
        </div>

        <div className="grid grid-cols-4 gap-2" data-testid="field-buttons">
          {FIELDS.map((field) => {
            const enabled = fieldEnabled(field);
            const selected = active === field;
            return (
              <button
                key={field}
                type="button"
                disabled={!enabled}
                aria-pressed={selected}
                onClick={() => selectField(field)}
                data-testid={`field-btn-${field}`}
                className={`min-h-11 rounded-md border text-sm font-semibold ${
                  selected
                    ? 'border-accent bg-accent-soft text-ink'
                    : 'border-border bg-surface text-ink'
                } disabled:cursor-not-allowed disabled:border-border disabled:bg-surface disabled:text-muted disabled:opacity-60`}
              >
                {FIELD_LABEL[field]}
              </button>
            );
          })}
        </div>

        <div className="grid grid-cols-4 grid-rows-5 gap-2 font-mono text-lg select-none" data-testid="keypad">
          <button
            type="button"
            onClick={backspace}
            className="col-start-3 row-start-1 min-h-12 rounded-md border border-border bg-surface py-2 text-sm text-ink hover:bg-surface-muted"
            aria-label="一文字削除"
          >
            ⌫
          </button>
          <button
            type="button"
            onClick={onClose}
            className="col-start-4 row-start-1 min-h-12 rounded-md border border-border bg-surface py-2 text-sm text-ink hover:bg-surface-muted"
            aria-label="閉じる"
          >
            <Icon name="close" size={18} className="mx-auto" />
          </button>

          {DIGIT_BTNS.map(({ d, cls }) => (
            <button
              key={d}
              type="button"
              onClick={() => appendDigit(d)}
              className={`min-h-12 rounded-md border border-border bg-surface py-2 text-ink hover:bg-surface-muted ${cls}`}
            >
              {d}
            </button>
          ))}

          <button
            type="button"
            onClick={advancePlus}
            disabled={!plusEnabled}
            className="col-start-4 row-span-2 row-start-2 flex min-h-12 flex-col items-center justify-center rounded-md border border-border bg-surface text-sm text-ink hover:bg-surface-muted disabled:cursor-not-allowed disabled:opacity-40"
            data-testid="plus-btn"
            title="条の枝番（の）を入力"
          >
            <span>+</span>
            <span className="mt-0.5 text-xs text-muted">の</span>
          </button>

          <button
            type="button"
            onClick={() => appendDigit('0')}
            className="col-span-2 col-start-1 row-start-5 min-h-12 rounded-md border border-border bg-surface py-2 text-ink hover:bg-surface-muted"
          >
            0
          </button>

          <button
            type="button"
            onClick={advanceDot}
            disabled={!dotEnabled}
            className="col-start-3 row-start-5 flex min-h-12 flex-col items-center justify-center rounded-md border border-border bg-surface text-sm text-ink hover:bg-surface-muted disabled:cursor-not-allowed disabled:opacity-40"
            data-testid="dot-btn"
            title="次の欄（項・号）へ"
          >
            <span>.</span>
            <span className="mt-0.5 text-xs text-muted">{dotLabel}</span>
          </button>

          <button
            type="button"
            onClick={submit}
            disabled={!moveEnabled}
            className="col-start-4 row-span-2 row-start-4 flex min-h-12 items-center justify-center rounded-md bg-accent text-sm font-semibold text-white hover:bg-accent-strong disabled:cursor-not-allowed disabled:opacity-40"
            data-testid="enter-btn"
          >
            移動
          </button>
        </div>

      </div>
    </Modal>
  );
}

function renderNaturalLabel(
  vals: Record<FieldKey, string>,
  active: FieldKey,
) {
  const cls = (key: FieldKey) =>
    active === key ? 'underline decoration-2 decoration-ink animate-pulse' : '';
  const placeholder = (key: FieldKey) =>
    active === key ? '_' : '';

  const parts: React.ReactNode[] = [];
  parts.push(
    <span key="a-pre">第</span>,
    <span key="a-val" className={cls('article')}>
      {vals.article || placeholder('article')}
    </span>,
    <span key="a-suf">条</span>,
  );
  if (active === 'of' || vals.of) {
    parts.push(
      <span key="o-pre">の</span>,
      <span key="o-val" className={cls('of')}>
        {vals.of || placeholder('of')}
      </span>,
    );
  }
  if (active === 'paragraph' || vals.paragraph) {
    parts.push(
      <span key="p-pre"> 第</span>,
      <span key="p-val" className={cls('paragraph')}>
        {vals.paragraph || placeholder('paragraph')}
      </span>,
      <span key="p-suf">項</span>,
    );
  }
  if (active === 'item' || vals.item) {
    parts.push(
      <span key="i-pre">第</span>,
      <span key="i-val" className={cls('item')}>
        {vals.item || placeholder('item')}
      </span>,
      <span key="i-suf">号</span>,
    );
  }
  return parts;
}
