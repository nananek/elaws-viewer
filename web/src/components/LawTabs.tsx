import { useState } from 'react';
import { Link, useMatchRoute, useNavigate } from '@tanstack/react-router';
import { useTabs } from '../state/tabs.js';
import { Icon } from './Icon.js';

export function LawTabs() {
  const tabs = useTabs((s) => s.tabs);
  const close = useTabs((s) => s.close);
  const move = useTabs((s) => s.move);
  const matchRoute = useMatchRoute();
  const navigate = useNavigate();
  const [dragLawId, setDragLawId] = useState<string | null>(null);
  const [dropIndex, setDropIndex] = useState<number | null>(null);

  if (tabs.length === 0) return null;

  return (
    <div
      data-testid="law-tabs"
      className="shrink-0 border-b border-border bg-surface px-2 py-1.5 flex flex-nowrap items-center gap-1 overflow-x-auto"
      aria-label="開いている法令"
    >
      {tabs.map((t, i) => {
        const active = matchRoute({ to: '/law/$lawId', params: { lawId: t.lawId } });
        const isDragging = dragLawId === t.lawId;
        const dropBefore = dropIndex === i && dragLawId !== null && dragLawId !== t.lawId;
        const dropAfter =
          dropIndex === i + 1 && dragLawId !== null && dragLawId !== t.lawId;
        return (
          <div
            key={t.lawId}
            draggable
            onDragStart={(e) => {
              setDragLawId(t.lawId);
              e.dataTransfer.effectAllowed = 'move';
              e.dataTransfer.setData('text/plain', t.lawId);
            }}
            onDragOver={(e) => {
              if (dragLawId === null) return;
              e.preventDefault();
              e.dataTransfer.dropEffect = 'move';
              const rect = e.currentTarget.getBoundingClientRect();
              const before = e.clientX < rect.left + rect.width / 2;
              setDropIndex(before ? i : i + 1);
            }}
            onDragLeave={() => {}}
            onDrop={(e) => {
              e.preventDefault();
              if (dragLawId === null) return;
              const from = tabs.findIndex((x) => x.lawId === dragLawId);
              let to = dropIndex ?? i;
              if (from !== -1 && from < to) to -= 1;
              move(dragLawId, to);
              setDragLawId(null);
              setDropIndex(null);
            }}
            onDragEnd={() => {
              setDragLawId(null);
              setDropIndex(null);
            }}
            data-tab-law-id={t.lawId}
            data-active={active ? '1' : '0'}
            className={`group relative flex shrink-0 items-center gap-1 rounded-md pl-3 pr-1 py-1 text-sm ${
              active
                ? 'bg-accent-soft font-semibold text-accent-strong'
                : 'text-muted hover:bg-surface-muted hover:text-ink'
            } ${isDragging ? 'opacity-40' : ''}`}
          >
            {dropBefore && (
              <span aria-hidden className="absolute -left-0.5 top-1 bottom-1 w-0.5 rounded bg-accent" />
            )}
            {dropAfter && (
              <span aria-hidden className="absolute -right-0.5 top-1 bottom-1 w-0.5 rounded bg-accent" />
            )}
            <Link
              to="/law/$lawId"
              params={{ lawId: t.lawId }}
              className="max-w-[16rem] truncate"
              title={t.title}
              draggable={false}
            >
              {t.title}
            </Link>
            <button
              type="button"
              onClick={(e) => {
                e.preventDefault();
                close(t.lawId);
                if (active) {
                  const remaining = useTabs.getState().tabs;
                  if (remaining.length > 0) {
                    void navigate({
                      to: '/law/$lawId',
                      params: { lawId: remaining[remaining.length - 1]!.lawId },
                    });
                  } else {
                    void navigate({ to: '/' });
                  }
                }
              }}
              data-tab-close
              className={
                'inline-flex items-center justify-center rounded text-muted hover:bg-surface hover:text-ink ' +
                'h-8 w-8 pointer-coarse:h-11 pointer-coarse:w-11 ' +
                (active ? 'visible' : 'invisible pointer-fine:group-hover:visible')
              }
              aria-label={`タブを閉じる: ${t.title}`}
              title="閉じる"
            >
              <Icon name="close" size={16} />
            </button>
          </div>
        );
      })}
    </div>
  );
}
