import type { LawNode } from '@elaws/shared/types';
import type { JSX } from 'react';

function splitParentheticals(text: string): Array<{ text: string; paren: boolean }> {
  const out: Array<{ text: string; paren: boolean }> = [];
  let depth = 0;
  let start = 0;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (ch === '（') {
      if (depth === 0) {
        if (i > start) out.push({ text: text.slice(start, i), paren: false });
        start = i;
      }
      depth++;
    } else if (ch === '）' && depth > 0) {
      depth--;
      if (depth === 0) {
        out.push({ text: text.slice(start, i + 1), paren: true });
        start = i + 1;
      }
    }
  }
  if (start < text.length) {
    out.push({ text: text.slice(start), paren: false });
  }
  return out;
}

/**
 * Render running text. Parenthetical segments (（…）) are muted and slightly
 * smaller but keep the Mincho body face; the rest also inherits Mincho. Text
 * nodes are split, but their concatenation is unchanged so selection offsets
 * stay valid.
 */
function renderInlineText(text: string): JSX.Element[] {
  return splitParentheticals(text).map((part, i) =>
    part.paren ? (
      <span key={`p-${i}`} className="law-paren">
        {part.text}
      </span>
    ) : (
      <span key={`t-${i}`}>{part.text}</span>
    ),
  );
}

function renderParagraphContent(n: LawNode): JSX.Element[] {
  return (n.children ?? [])
    .filter((c) => c.kind !== 'paragraphNum' && c.kind !== 'item')
    .map((c) => renderNode(c));
}

function paragraphItems(n: LawNode): LawNode[] {
  return (n.children ?? []).filter((c) => c.kind === 'item');
}

/**
 * e-Gov の HTML と同じ段落番号を返す。XML に ParagraphNum がある場合は
 * その表記（例: ２）をそのまま使い、無い場合（憲法など）は第2項以降に
 * 丸数字（②…）を補う。第1項は条文番号と同じ行なので番号を付けない。
 */
function paragraphNumberText(n: LawNode): string | null {
  // 前文は e-Gov の HTML にも項番号がない。
  if (n.anchor.startsWith('前0')) return null;
  const num = (n.children ?? []).find((c) => c.kind === 'paragraphNum');
  if (num?.text.trim()) return num.text;
  const match = n.anchor.match(/\/項(\d+)/);
  const ordinal = match ? Number(match[1]) : 1;
  if (ordinal <= 1) return null;
  if (ordinal <= 20) return String.fromCodePoint(0x2460 + ordinal - 1);
  if (ordinal <= 35) return String.fromCodePoint(0x3251 + ordinal - 21);
  if (ordinal <= 50) return String.fromCodePoint(0x32b1 + ordinal - 36);
  return `(${ordinal})`;
}

/**
 * Render a LawNode tree to React elements with data-anchor / data-row
 * attributes so that overlays and selection capture can locate positions.
 *
 * `depth` is the nesting level for `item`/Subitem. depth=0 is an item
 * directly under a paragraph; depth=1 is a Subitem (イ/ロ/ハ); depth=2 is a
 * sub-subitem. Items render as block-level hanging-indent boxes so nested
 * Subitems naturally stack vertically instead of becoming flex siblings on
 * one line (regression from previous `flex gap-2 pl-8` styling).
 */
export function renderNode(n: LawNode, depth = 0): JSX.Element {
  switch (n.kind) {
    case 'lawTitle':
      return (
        <h1
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="mt-6 mb-4 text-2xl font-bold text-ink"
        >
          {n.text}
        </h1>
      );

    case 'enactStatement':
      return (
        <p
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="my-2 text-base text-muted"
        >
          {n.text}
        </p>
      );

    case 'preamble':
      return (
        <section key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="my-6">
          <h2 className="mb-2 text-lg font-semibold text-ink">前文</h2>
          {(n.children ?? []).map((c) => renderNode(c))}
        </section>
      );

    case 'part':
      return (
        <h2
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="mt-10 mb-3 border-l-4 border-accent/50 pl-3 text-xl font-bold text-ink"
        >
          {n.text}
        </h2>
      );
    case 'chapter':
      return (
        <h3 key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="mt-8 mb-2 text-lg font-semibold text-ink">
          {n.text}
        </h3>
      );
    case 'section':
      return (
        <h4 key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="mt-6 mb-1 text-base font-semibold text-ink">
          {n.text}
        </h4>
      );
    case 'subsection':
    case 'division':
      return (
        <h5 key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="mt-4 mb-1 text-base font-medium text-ink">
          {n.text}
        </h5>
      );

    case 'article': {
      const children = n.children ?? [];
      const caption = children.find((c) => c.kind === 'articleCaption');
      const title = children.find((c) => c.kind === 'articleTitle');
      const paragraphs = children.filter((c) => c.kind === 'paragraph');
      const others = children.filter(
        (c) => c.kind !== 'articleCaption' && c.kind !== 'articleTitle' && c.kind !== 'paragraph',
      );
      const first = paragraphs[0];
      return (
        <article
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-article my-3"
        >
          {caption && renderNode(caption)}
          {title ? (
            <div
              className="law-article-line"
              data-anchor={first?.anchor ?? title.anchor}
              data-row={first?.row ?? title.row}
            >
              {renderNode(title)}
              {first ? (
                <>
                  {'　'}
                  {renderParagraphContent(first)}
                </>
              ) : null}
            </div>
          ) : first ? (
            renderNode(first)
          ) : null}
          {first ? paragraphItems(first).map((c) => renderNode(c)) : null}
          {paragraphs.slice(first ? 1 : 0).map((c) => renderNode(c))}
          {others.map((c) => renderNode(c))}
        </article>
      );
    }

    case 'articleCaption':
      return (
        <div
          key={n.anchor + '-cap'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-article-caption mb-0.5"
        >
          {n.text}
        </div>
      );

    case 'articleTitle':
      return (
        <span
          key={n.anchor + '-title'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-article-title"
        >
          {n.text}
        </span>
      );

    case 'paragraph': {
      const numNode = (n.children ?? []).find((c) => c.kind === 'paragraphNum');
      const number = paragraphNumberText(n);
      return (
        <div
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-paragraph"
        >
          <div className="law-paragraph-line">
            {number ? (
              <>
                <span
                  data-anchor={numNode?.anchor}
                  data-row={numNode?.row ?? n.row}
                  className="law-paragraph-num"
                >
                  {number}
                </span>
                {'　'}
              </>
            ) : null}
            {renderParagraphContent(n)}
          </div>
          {paragraphItems(n).map((c) => renderNode(c))}
        </div>
      );
    }

    case 'paragraphNum':
      return (
        <span
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-paragraph-num"
        >
          {n.text}
        </span>
      );

    case 'sentence':
    case 'paragraphSentence':
      return (
        <span key={n.anchor} data-anchor={n.anchor} data-row={n.row}>
          {renderInlineText(n.text)}
        </span>
      );

    case 'item': {
      const kids = n.children ?? [];
      const title = kids.find((c) => c.kind === 'itemTitle');
      const nested = kids.filter((c) => c.kind === 'item');
      const body = kids.filter((c) => c.kind !== 'item' && c.kind !== 'itemTitle');
      const level = Math.min(depth, 5);
      return (
        <div
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          data-depth={depth}
          className="law-item"
        >
          <div className={`law-item-line law-item-depth-${level}`}>
            {title ? (
              <>
                {renderNode(title)}
                {'　'}
              </>
            ) : null}
            {withSentenceSpacers(body, depth + 1)}
          </div>
          {nested.map((c) => renderNode(c, depth + 1))}
        </div>
      );
    }

    case 'itemTitle':
      return (
        <span
          key={n.anchor + '-num'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-item-num"
        >
          {n.text}
        </span>
      );

    case 'itemSentence':
    case 'itemColumn':
      return (
        <span key={n.anchor} data-anchor={n.anchor} data-row={n.row}>
          {renderInlineText(n.text)}
        </span>
      );

    case 'text':
      return (
        <p key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="my-1">
          {renderInlineText(n.text)}
        </p>
      );

    default:
      return (
        <div key={n.anchor} data-anchor={n.anchor} data-row={n.row}>
          {n.text}
          {(n.children ?? []).map((c) => renderNode(c, depth + 1))}
        </div>
      );
  }
}

/**
 * Inside an `item`, insert a full-width spacer between consecutive
 * `itemColumn` nodes. e-Gov's `<ItemSentence><Column>…</Column><Column>…`
 * (会社法 2 条 1 号: 「会社」「株式会社、合名会社…」) must not run
 * together, while separate `<Sentence>` nodes in the same item are
 * continuous prose and must stay joined.
 * The spacer is a real inline-flow element (not a CSS margin) so it
 * survives <mark>/overlay rewrap without disturbing offsets.
 */
function withSentenceSpacers(
  children: ReadonlyArray<LawNode>,
  depth: number,
): JSX.Element[] {
  const out: JSX.Element[] = [];
  let prevWasColumn = false;
  for (const c of children) {
    const isColumn = c.kind === 'itemColumn';
    if (prevWasColumn && isColumn) {
      out.push(
        <span
          key={c.anchor + '-spacer'}
          className="inline-block mr-1"
          aria-hidden="true"
        >
          {'　'}
        </span>,
      );
    }
    out.push(renderNode(c, depth));
    prevWasColumn = isColumn;
  }
  return out;
}
