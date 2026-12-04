import { STYLE_MAP } from '@elaws/shared/styles';

interface Props {
  x: number;
  y: number;
  bottom: number;
  currentStyle: number;
  onPick: (style: number) => void;
  onDelete: () => void;
  onDismiss: () => void;
}

const MARKER_STYLES = [0, 1, 2, 3, 4, 11, 104];
const UNDERLINE_STYLES = [8, 7, 6, 5, 9, 10, 12];

function isCoarsePointer(): boolean {
  if (typeof window === 'undefined') return false;
  return window.matchMedia('(pointer: coarse)').matches;
}

export function EditSelectionMenu({
  x,
  y,
  bottom,
  currentStyle,
  onPick,
  onDelete,
  onDismiss,
}: Props) {
  const coarse = isCoarsePointer();
  const top = coarse ? bottom + 8 : y;
  const translateY = coarse ? '' : '-translate-y-[110%]';
  return (
    <div
      role="dialog"
      data-testid="edit-selection-menu"
      className={`fixed z-50 flex max-w-[calc(100vw-0.5rem)] -translate-x-1/2 flex-col gap-2 rounded-md border border-border bg-surface p-2 shadow-md ${translateY}`}
      style={{ left: x, top }}
      onMouseDown={(e) => e.preventDefault()}
    >
      <div className="flex gap-1.5 flex-wrap justify-center">
        {MARKER_STYLES.map((s) => {
          const spec = STYLE_MAP[s]!;
          const active = s === currentStyle;
          return (
            <button
              key={s}
              type="button"
              onClick={() => onPick(s)}
              title={`マーカー ${spec.color} (style=${s})`}
              aria-label={`マーカー ${spec.color}`}
              data-testid={`edit-style-chip-${s}`}
              className={
                'h-11 w-11 rounded border shadow-sm ' +
                (active ? 'border-accent ring-2 ring-accent' : 'border-border')
              }
              style={{ background: spec.hex }}
            />
          );
        })}
      </div>
      <div className="flex gap-1.5 flex-wrap justify-center">
        {UNDERLINE_STYLES.map((s) => {
          const spec = STYLE_MAP[s]!;
          const active = s === currentStyle;
          return (
            <button
              key={s}
              type="button"
              onClick={() => onPick(s)}
              title={`下線 ${spec.color} (style=${s})`}
              aria-label={`下線 ${spec.color}`}
              data-testid={`edit-style-chip-${s}`}
              className={
                'flex h-11 w-11 items-end justify-center rounded-md border bg-surface-muted pb-2 ' +
                (active ? 'border-accent ring-2 ring-accent' : 'border-border')
              }
            >
              <span
                className="block w-6 h-1.5 rounded-full"
                style={{ background: spec.hex }}
              />
            </button>
          );
        })}
      </div>
      <div className="flex justify-between items-center gap-2 pt-0.5">
        <button
          type="button"
          onClick={onDelete}
          aria-label="削除"
          data-testid="edit-selection-delete"
          className="btn btn-danger btn-sm h-11"
        >
          削除
        </button>
        <button
          type="button"
          onClick={onDismiss}
          aria-label="キャンセル"
          data-testid="edit-selection-dismiss"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-border bg-surface text-xl leading-none text-muted hover:bg-surface-muted hover:text-ink"
        >
          ×
        </button>
      </div>
    </div>
  );
}
