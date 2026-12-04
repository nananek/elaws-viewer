import type { LawNode } from '@elaws/shared/types';
import type { JSX } from 'react';

function circledNumber(value: number): string {
  if (value >= 1 && value <= 20) return String.fromCodePoint(0x2460 + value - 1);
  if (value >= 21 && value <= 35) return String.fromCodePoint(0x3251 + value - 21);
  if (value >= 36 && value <= 50) return String.fromCodePoint(0x32b1 + value - 36);
  return `(${value})`;
}

/** e-Gov の項番号は全角数字（例: ２）なので半角に直して数値化する。 */
function paragraphNumber(text: string): number | null {
  const ascii = text
    .trim()
    .replace(/[０-９]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0));
  const value = Number(ascii);
  return Number.isInteger(value) ? value : null;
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

    case 'article':
      return (
        <article
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="my-3"
        >
          {(n.children ?? []).map((c) => renderNode(c))}
        </article>
      );

    case 'articleCaption':
      return (
        <div
          key={n.anchor + '-cap'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="mb-0.5 text-sm font-sans text-ink"
        >
          {n.text}
        </div>
      );

    case 'articleTitle':
      return (
        <h6
          key={n.anchor + '-title'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="mb-1 font-bold text-ink"
        >
          {n.text}
        </h6>
      );

    case 'paragraph': {
      const children = n.children ?? [];
      const numNode = children.find((c) => c.kind === 'paragraphNum');
      const value = numNode ? paragraphNumber(numNode.text) : 1;
      const number = value != null ? circledNumber(value) : (numNode?.text ?? '①');
      return (
        <div
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-paragraph my-2"
        >
          {numNode ? (
            <span
              data-anchor={numNode.anchor}
              data-row={numNode.row}
              className="law-paragraph-num"
            >
              {number}
            </span>
          ) : (
            <span className="law-paragraph-num">{number}</span>
          )}
          {children.filter((c) => c.kind !== 'paragraphNum').map((c) => renderNode(c))}
        </div>
      );
    }

    case 'paragraphNum':
      return (
        <span
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-item-num text-ink"
        >
          {n.text}
        </span>
      );

    case 'sentence':
    case 'paragraphSentence':
      return (
        <span key={n.anchor} data-anchor={n.anchor} data-row={n.row}>
          {n.text}
        </span>
      );

    case 'item':
      return (
        <div
          key={n.anchor}
          data-anchor={n.anchor}
          data-row={n.row}
          data-depth={depth}
          className="law-item my-1"
          style={{
            // 号は本文より1字下げ、折り返しはさらに1字下げる（ぶら下げ）。
            paddingLeft: `${(2 + depth) * 1}em`,
            textIndent: '-1em',
          }}
        >
          {withSentenceSpacers(n.children ?? [], depth + 1)}
        </div>
      );

    case 'itemTitle':
      return (
        <span
          key={n.anchor + '-num'}
          data-anchor={n.anchor}
          data-row={n.row}
          className="law-item-num text-ink"
        >
          {n.text}
        </span>
      );

    case 'itemSentence':
      return (
        <span key={n.anchor} data-anchor={n.anchor} data-row={n.row}>
          {n.text}
        </span>
      );

    case 'text':
      return (
        <p key={n.anchor} data-anchor={n.anchor} data-row={n.row} className="my-1">
          {n.text}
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
 * Inside an `item`, insert a thin spacer between consecutive `itemSentence`
 * / `sentence` children so the「定義語」 and 「定義文」 (parsed from
 * `<ItemSentence><Column>…</Column><Column>…</Column>` in e-Gov XML —
 * 会社法 2 条 1 号: 「会社」「株式会社、合名会社…」) don't run together.
 * The spacer is a real inline-flow element (not a CSS margin) so it
 * survives <mark>/overlay rewrap without disturbing offsets.
 */
function withSentenceSpacers(
  children: ReadonlyArray<LawNode>,
  depth: number,
): JSX.Element[] {
  const out: JSX.Element[] = [];
  let prevWasSentence = false;
  for (const c of children) {
    const isSentence = c.kind === 'itemSentence' || c.kind === 'sentence';
    if (prevWasSentence && isSentence) {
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
    prevWasSentence = isSentence;
  }
  return out;
}
