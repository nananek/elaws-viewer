interface TocEntry {
  anchor: string;
  text: string;
  level: 'part' | 'chapter' | 'section' | 'subsection' | 'article';
}

interface Props {
  toc: TocEntry[];
  onJump: (anchor: string) => void;
}

const INDENT: Record<TocEntry['level'], string> = {
  part: 'pl-0 font-semibold text-ink mt-3',
  chapter: 'pl-2 font-medium',
  section: 'pl-4',
  subsection: 'pl-6',
  article: 'pl-8 text-sm text-muted',
};

export function TocSidebar({ toc, onJump }: Props) {
  return (
    <nav aria-label="目次">
      <h2 className="mb-2 text-sm font-semibold text-muted">目次</h2>
      <ul className="space-y-0.5 text-sm">
        {toc.map((e, i) => (
          <li key={`${e.anchor}-${i}`} className={INDENT[e.level]}>
            <button
              type="button"
              onClick={() => onJump(e.anchor)}
              className="w-full truncate rounded px-1 py-1 text-left hover:bg-surface-muted hover:text-ink"
              title={e.text}
            >
              {e.text}
            </button>
          </li>
        ))}
      </ul>
    </nav>
  );
}
