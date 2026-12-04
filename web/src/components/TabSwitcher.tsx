import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from '@tanstack/react-router';
import { useTabs } from '../state/tabs.js';
import { Icon } from './Icon.js';

interface Props {
  currentLawId: string;
}

export function TabSwitcher({ currentLawId }: Props) {
  const tabs = useTabs((s) => s.tabs);
  const close = useTabs((s) => s.close);
  const navigate = useNavigate();
  const [open, setOpen] = useState(false);
  const wrapRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    function onPointerDown(e: PointerEvent) {
      if (!wrapRef.current?.contains(e.target as Node)) setOpen(false);
    }
    function onKey(e: KeyboardEvent) {
      if (e.key === 'Escape') setOpen(false);
    }
    window.addEventListener('pointerdown', onPointerDown, true);
    window.addEventListener('keydown', onKey, true);
    return () => {
      window.removeEventListener('pointerdown', onPointerDown, true);
      window.removeEventListener('keydown', onKey, true);
    };
  }, [open]);

  if (tabs.length === 0) return null;

  return (
    <div className="relative" ref={wrapRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="btn btn-secondary btn-sm"
        title="開いている法令を切り替え"
        aria-haspopup="menu"
        aria-expanded={open}
        data-testid="tab-switcher-button"
      >
        <Icon name="list" size={16} />
        タブ ({tabs.length})
      </button>
      {open && (
        <div
          role="menu"
          className="absolute right-0 top-full z-30 mt-1 max-h-[60vh] w-72 max-w-[90vw] overflow-y-auto rounded-md border border-border bg-surface py-1 shadow-lg"
          data-testid="tab-switcher-menu"
        >
          {tabs.map((t) => {
            const active = t.lawId === currentLawId;
            return (
              <div
                key={t.lawId}
                data-tab-switcher-law-id={t.lawId}
                data-active={active ? '1' : '0'}
                className={`flex items-center gap-1 pl-2 pr-1 ${
                  active ? 'bg-accent-soft' : 'hover:bg-surface-muted'
                }`}
              >
                <Link
                  to="/law/$lawId"
                  params={{ lawId: t.lawId }}
                  className="flex-1 truncate py-2 text-sm text-ink"
                  title={t.title}
                  onClick={() => setOpen(false)}
                >
                  {active && <span className="mr-1 text-accent">●</span>}
                  {t.title}
                </Link>
                <button
                  type="button"
                  onClick={(e) => {
                    e.preventDefault();
                    e.stopPropagation();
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
                      setOpen(false);
                    }
                  }}
                  className="inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-md text-muted hover:bg-surface-muted hover:text-ink"
                  aria-label={`タブを閉じる: ${t.title}`}
                  title="閉じる"
                  data-tab-switcher-close
                >
                  <Icon name="close" size={16} />
                </button>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
