import { useEffect, useRef, type ReactNode } from 'react';

interface Props {
  open: boolean;
  onClose: () => void;
  /** id of the visible heading inside the dialog. */
  labelledBy?: string;
  /** Fallback accessible name when there is no visible heading. */
  label?: string;
  testId?: string;
  className?: string;
  children: ReactNode;
}

/**
 * Thin wrapper around the native <dialog> element.
 *
 * The browser owns focus containment, the top layer, Esc and the mobile back
 * gesture. We only synchronise `open` with showModal()/close() and add a
 * click-outside fallback for browsers that do not support `closedby="any"`.
 */
export function Modal({ open, onClose, labelledBy, label, testId, className = '', children }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const pressedOutside = useRef(false);

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    if (open && !dialog.open) dialog.showModal();
    if (!open && dialog.open) dialog.close();
  }, [open]);

  useEffect(() => {
    const dialog = ref.current;
    if (!dialog) return;
    const onCancel = (e: Event) => {
      e.preventDefault();
      onClose();
    };
    const onNativeClose = () => onClose();
    dialog.addEventListener('cancel', onCancel);
    dialog.addEventListener('close', onNativeClose);
    return () => {
      dialog.removeEventListener('cancel', onCancel);
      dialog.removeEventListener('close', onNativeClose);
    };
  }, [onClose]);

  function outside(e: React.PointerEvent<HTMLDialogElement>): boolean {
    const r = e.currentTarget.getBoundingClientRect();
    return e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom;
  }

  // Do not leave a closed <dialog> in the DOM. Aside from avoiding duplicate
  // test ids when several modals are mounted, this makes "closed" unambiguous
  // to assistive technology and to query-based tests.
  if (!open) return null;

  return (
    <dialog
      ref={ref}
      aria-labelledby={labelledBy}
      aria-label={label}
      data-testid={testId}
      className={className}
      {...({ closedby: 'any' } as Record<string, string>)}
      onPointerDown={(e) => { pressedOutside.current = outside(e); }}
      onPointerUp={(e) => {
        if (pressedOutside.current && outside(e)) onClose();
        pressedOutside.current = false;
      }}
    >
      {children}
    </dialog>
  );
}
