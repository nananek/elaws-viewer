import { STYLE_MAP } from '@elaws/shared/styles';

interface Props {
  x: number;
  /** Viewport Y at the TOP of the selection rect (used when popup goes above). */
  y: number;
  /** Viewport Y at the BOTTOM of the selection rect (used when popup goes below). */
  bottom: number;
  onPick: (style: number) => void;
  onDismiss: () => void;
}

const MARKER_STYLES = [0, 1, 2, 3, 4, 11, 104];
const UNDERLINE_STYLES = [8, 7, 6, 5, 9, 10, 12];

// On touch devices iOS Safari's native selection callout (Copy / Look Up /
// Share) sits directly above the selection rect. Render BELOW the rect
// instead so the two don't overlap. On mouse/desktop keep the original
// "above" placement.
function isCoarsePointer(): boolean {
  if (typeof window === 'undefined') return false;
  return window.matchMedia('(pointer: coarse)').matches;
}

export function SelectionMenu({ x, y, bottom, onPick, onDismiss }: Props) {
  const coarse = isCoarsePointer();
  const top = coarse ? bottom + 8 : y;
  const translateY = coarse ? '' : '-translate-y-[110%]';
  return (
    <div
      role="dialog"
      data-testid="selection-menu"
      className={`fixed z-50 flex max-w-[calc(100vw-0.5rem)] -translate-x-1/2 flex-col gap-2 rounded-md border border-border bg-surface p-2 shadow-md ${translateY}`}
      style={{ left: x, top }}
      onMouseDown={(e) => e.preventDefault()}
    >
      <div className="flex gap-1.5 flex-wrap justify-center">
        {MARKER_STYLES.map((s) => {
          const spec = STYLE_MAP[s]!;
          return (
            <button
              key={s}
              type="button"
              onClick={() => onPick(s)}
              title={`マーカー ${spec.color} (style=${s})`}
              aria-label={`マーカー ${spec.color}`}
              data-testid={`style-chip-${s}`}
              className="h-11 w-11 rounded border border-border shadow-sm"
              style={{ background: spec.hex }}
            />
          );
        })}
      </div>
      <div className="flex gap-1.5 flex-wrap justify-center">
        {UNDERLINE_STYLES.map((s) => {
          const spec = STYLE_MAP[s]!;
          return (
            <button
              key={s}
              type="button"
              onClick={() => onPick(s)}
              title={`下線 ${spec.color} (style=${s})`}
              aria-label={`下線 ${spec.color}`}
              data-testid={`style-chip-${s}`}
              className="flex h-11 w-11 items-end justify-center rounded-md border border-border bg-surface-muted pb-2"
            >
              <span
                className="block w-6 h-1.5 rounded-full"
                style={{ background: spec.hex }}
              />
            </button>
          );
        })}
      </div>
      <div className="flex justify-end pt-0.5">
        <button
          type="button"
          onClick={onDismiss}
          aria-label="キャンセル"
          data-testid="selection-menu-dismiss"
          className="flex h-11 w-11 items-center justify-center rounded-md border border-border bg-surface text-xl leading-none text-muted hover:bg-surface-muted hover:text-ink"
        >
          ×
        </button>
      </div>
    </div>
  );
}
