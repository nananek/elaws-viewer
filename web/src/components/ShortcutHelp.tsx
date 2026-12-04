import { useEffect, useState } from 'react';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

const SHORTCUTS: Array<{ keys: string; what: string }> = [
  { keys: 'g /', what: 'このヘルプを開く / 閉じる' },
  { keys: '?', what: '法令名検索モーダルを開く (タブ / 既DL / e-Gov)' },
  { keys: '/', what: '法令ビューア: 表示中の法令の中をテキスト検索' },
  { keys: '=', what: '法令ビューア: 条文番号ジャンプ' },
  { keys: '0–9 . +', what: 'ジャンプモーダル: 数字追記 / 次フィールドへ' },
  { keys: 'j / k', what: '法令ビューア: 次/前の最小単位 (条→項→号) にフォーカス移動' },
  { keys: 'f / b', what: '法令ビューア: 1ページ送り / 戻し' },
  { keys: 'Enter', what: 'ジャンプモーダル / 検索モーダルで決定' },
  { keys: 'Esc', what: 'モーダル / 入力欄を閉じる' },
];

export function ShortcutHelp() {
  const [open, setOpen] = useState(false);

  // Trigger: `g` followed by `/` within 1 second (vim-style chord).
  useEffect(() => {
    let gPressedAt = 0;
    function onKey(e: KeyboardEvent) {
      const t = e.target as HTMLElement | null;
      const inField =
        t &&
        (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable);
      if (inField) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      if (!open && document.querySelector('dialog[open]')) return;

      if (e.key === 'g') {
        gPressedAt = Date.now();
        return;
      }
      if (e.key === '/' && Date.now() - gPressedAt < 1000) {
        e.preventDefault();
        e.stopPropagation();
        gPressedAt = 0;
        setOpen((v) => !v);
        return;
      }
      gPressedAt = 0;
      if (e.key === 'Escape' && open) {
        setOpen(false);
      }
    }
    window.addEventListener('keydown', onKey, { capture: true });
    return () =>
      window.removeEventListener('keydown', onKey, {
        capture: true,
      } as EventListenerOptions);
  }, [open]);

  return (
    <>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="icon-btn fixed bottom-4 right-4 z-40 rounded-full"
        aria-label="キーボードショートカット (g / で開閉)"
        title="キーボードショートカット (g / で開閉)"
        data-testid="shortcut-help-button"
      >
        ?
      </button>

      <Modal
        open={open}
        onClose={() => setOpen(false)}
        labelledBy="shortcut-help-title"
        testId="shortcut-help-modal"
        className="max-w-lg"
      >
        <div className="dialog-header">
          <h2 id="shortcut-help-title" className="text-base font-bold text-ink">キーボードショートカット</h2>
          <button
            type="button"
            onClick={() => setOpen(false)}
            className="icon-btn ml-auto"
            aria-label="閉じる"
          >
            <Icon name="close" size={18} />
          </button>
        </div>
        <div className="dialog-body">
          <table className="w-full text-sm">
            <tbody>
              {SHORTCUTS.map((s) => (
                <tr key={s.keys} className="border-t border-border first:border-t-0">
                  <th className="whitespace-nowrap py-2 pr-4 text-left font-mono text-sm font-medium text-ink">
                    {s.keys}
                  </th>
                  <td className="py-2 text-muted">{s.what}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Modal>
    </>
  );
}
