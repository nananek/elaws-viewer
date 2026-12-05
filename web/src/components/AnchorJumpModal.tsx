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
const DIGITS = ['7', '8', '9', '4', '5', '6', '1', '2', '3'];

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

  /** Physical keyboard `+` / `.` shortcut. The visible UI uses field buttons. */
  function advanceSmart() {
    if (!vals[active]) return;
    const n = parseInt(vals.article, 10);
    if (!Number.isFinite(n)) return;
    const ak = articleKey();
    const p = parseInt(vals.paragraph, 10);
    let next: FieldKey | null = null;
    if (active === 'article') {
      if (hasSubArticle(index, n)) next = 'of';
      else if (ak && hasMultipleParagraphs(index, ak)) next = 'paragraph';
    } else if (active === 'of') {
      if (ak && hasMultipleParagraphs(index, ak)) next = 'paragraph';
    } else if (active === 'paragraph') {
      if (ak && Number.isFinite(p) && hasItemsForParagraph(index, ak, p)) next = 'item';
    }
    if (next) setActive(next);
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
      if (e.key === '.' || e.key === '+') {
        e.preventDefault();
        advanceSmart();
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

        <div className="grid grid-cols-3 gap-2 font-mono text-lg select-none" data-testid="keypad">
          {DIGITS.map((d) => (
            <button
              key={d}
              type="button"
              onClick={() => appendDigit(d)}
              className="min-h-12 rounded-md border border-border bg-surface py-2 text-ink hover:bg-surface-muted"
            >
              {d}
            </button>
          ))}
          <button
            type="button"
            onClick={() => appendDigit('0')}
            className="col-span-2 min-h-12 rounded-md border border-border bg-surface py-2 text-ink hover:bg-surface-muted"
          >
            0
          </button>
          <button
            type="button"
            onClick={backspace}
            className="min-h-12 rounded-md border border-border bg-surface py-2 text-sm text-ink hover:bg-surface-muted"
            aria-label="一文字削除"
          >
            ⌫
          </button>
        </div>

        <button
          type="button"
          onClick={submit}
          disabled={!moveEnabled}
          className="btn btn-primary w-full"
          data-testid="enter-btn"
        >
          移動
        </button>

        <p className="text-xs text-muted">
          「条」「の」「項」「号」で入力する欄を選べます。
        </p>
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
