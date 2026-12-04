import { useEffect, useMemo, useRef, useState } from 'react';
import type { LawBody, LawNode } from '@elaws/shared/types';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  body: LawBody;
  onClose: () => void;
  onJump: (anchor: string) => void;
}

interface Hit {
  anchor: string;
  articleLabel: string;
  breadcrumb: string | null;
  pillar: string | null;
  body: string;
  itemTitle: string | null;
}

interface Frame {
  articleAnchor: string;
  articleLabel: string;
  paragraphNum: number | null;
  pillar: string | null;
  itemAnchor: string | null;
  itemNumber: string | null;
}

const EMPTY_FRAME: Frame = {
  articleAnchor: '',
  articleLabel: '',
  paragraphNum: null,
  pillar: null,
  itemAnchor: null,
  itemNumber: null,
};

function formatArticleLabel(articleAnchor: string): string {
  const m = articleAnchor.match(/^条(\d+)(?:_(\d+))?$/);
  if (!m) return articleAnchor;
  return m[2] ? `第${m[1]}条の${m[2]}` : `第${m[1]}条`;
}

function paragraphNumberFromAnchor(anchor: string): number | null {
  const m = anchor.match(/\/項(\d+)/);
  return m ? Number(m[1]) : null;
}

function paragraphPillar(paragraph: LawNode): string | null {
  const leadSentences = (paragraph.children ?? [])
    .filter((c) => c.kind === 'sentence' || c.kind === 'paragraphSentence')
    .map((c) => c.text)
    .filter(Boolean);
  if (leadSentences.length === 0) return null;
  return leadSentences.join('');
}

function searchBody(nodes: LawNode[], q: string, limit = 200): Hit[] {
  if (!q.trim()) return [];
  const needle = q;
  const out: Hit[] = [];

  function walk(n: LawNode, frame: Frame) {
    if (out.length >= limit) return;
    let next = frame;

    if (n.kind === 'article') {
      next = {
        ...frame,
        articleAnchor: n.anchor,
        articleLabel: formatArticleLabel(n.anchor),
        paragraphNum: null,
        pillar: null,
        itemAnchor: null,
        itemNumber: null,
      };
    } else if (n.kind === 'paragraph') {
      next = {
        ...next,
        paragraphNum: paragraphNumberFromAnchor(n.anchor),
        pillar: paragraphPillar(n),
        itemAnchor: null,
        itemNumber: null,
      };
    } else if (n.kind === 'item') {
      const titleNode = (n.children ?? []).find((c) => c.kind === 'itemTitle');
      next = {
        ...next,
        itemAnchor: n.anchor,
        itemNumber: titleNode?.text ?? next.itemNumber,
      };
    }

    const matchableKinds: ReadonlyArray<LawNode['kind']> = [
      'sentence',
      'paragraphSentence',
      'itemSentence',
      'itemColumn',
      'articleTitle',
      'articleCaption',
    ];
    if (matchableKinds.includes(n.kind) && n.text && n.text.includes(needle)) {
      const breadcrumbParts: string[] = [];
      if (next.paragraphNum != null) breadcrumbParts.push(`第${next.paragraphNum}項`);
      if (next.itemAnchor) {
        const m = next.itemAnchor.match(/\/号(\d+)/);
        breadcrumbParts.push(m ? `第${m[1]}号` : '号');
      }
      out.push({
        anchor: next.itemAnchor ?? n.anchor,
        articleLabel: next.articleLabel || '前文',
        breadcrumb: breadcrumbParts.length > 0 ? breadcrumbParts.join(' ') : null,
        pillar: next.itemAnchor ? next.pillar : null,
        body: n.text,
        itemTitle: next.itemAnchor ? next.itemNumber : null,
      });
    }

    for (const c of n.children ?? []) walk(c, next);
  }
  for (const n of nodes) walk(n, EMPTY_FRAME);
  return out;
}

function highlight(text: string, needle: string): React.ReactNode[] {
  if (!needle) return [text];
  const parts: React.ReactNode[] = [];
  let i = 0;
  while (i < text.length) {
    const j = text.indexOf(needle, i);
    if (j < 0) {
      parts.push(text.slice(i));
      break;
    }
    if (j > i) parts.push(text.slice(i, j));
    parts.push(
      <mark key={`m-${j}`} className="rounded bg-accent-soft px-0.5 text-ink">
        {needle}
      </mark>,
    );
    i = j + needle.length;
  }
  return parts;
}

export function InLawSearchModal({ body, onClose, onJump }: Props) {
  const [q, setQ] = useState('');
  const [debouncedQ, setDebouncedQ] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const t = window.setTimeout(() => setDebouncedQ(q.trim()), 150);
    return () => window.clearTimeout(t);
  }, [q]);

  useEffect(() => {
    const t = window.setTimeout(() => inputRef.current?.focus(), 0);
    return () => window.clearTimeout(t);
  }, []);

  const hits = useMemo(
    () => (debouncedQ.length >= 1 ? searchBody(body.nodes, debouncedQ) : []),
    [debouncedQ, body.nodes],
  );

  return (
    <Modal
      open
      onClose={onClose}
      labelledBy="in-law-search-title"
      testId="in-law-search-modal"
      className="max-w-3xl"
    >
      <div className="dialog-header">
        <div className="min-w-0">
          <h2 id="in-law-search-title" className="text-base font-bold text-ink">法令内検索</h2>
          <p className="truncate text-sm text-muted">{body.lawTitle}</p>
        </div>
        <button
          type="button"
          onClick={onClose}
          className="icon-btn ml-auto"
          aria-label="閉じる"
          data-testid="in-law-search-close"
        >
          <Icon name="close" size={18} />
        </button>
      </div>

      <div className="border-b border-border p-3">
        <label htmlFor="in-law-search-input" className="sr-only">検索語</label>
        <input
          id="in-law-search-input"
          ref={inputRef}
          type="search"
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="例: 善意, 取締役"
          className="input"
          data-testid="in-law-search-input"
        />
        {debouncedQ && (
          <div className="mt-2 text-sm text-muted">
            {hits.length} 件{hits.length >= 200 ? '（上限）' : ''}
          </div>
        )}
      </div>

      <div className="min-h-0 flex-1 space-y-2 overflow-y-auto p-3" data-testid="in-law-search-results">
        {hits.map((h, i) => (
          <button
            key={`${h.anchor}-${i}`}
            type="button"
            onClick={() => {
              onJump(h.anchor);
              onClose();
            }}
            className="block w-full rounded-md border border-border bg-surface p-3 text-left hover:border-accent hover:bg-accent-soft/40"
            data-testid="in-law-search-card"
          >
            <div className="mb-1 flex flex-wrap gap-2 text-sm text-muted">
              <span>{h.articleLabel}</span>
              {h.breadcrumb && <span>{h.breadcrumb}</span>}
            </div>
            {h.pillar && (
              <div className="mb-1 border-l-2 border-border pl-2 text-sm text-muted" data-testid="in-law-search-pillar">
                {highlight(h.pillar, debouncedQ)}
              </div>
            )}
            <div className="text-base text-ink">
              {h.itemTitle && <span className="mr-2 text-muted">{h.itemTitle}</span>}
              <span>{highlight(h.body, debouncedQ)}</span>
            </div>
          </button>
        ))}
      </div>
    </Modal>
  );
}
