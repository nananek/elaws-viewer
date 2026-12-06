import { useMemo, useState } from 'react';
import { computeRevisionStatus, REVISION_STATUS_LABEL, type RevisionStatus } from '@elaws/shared/revision';
import { useQueryClient } from '@tanstack/react-query';
import type { RoppoSet } from '../api/roppoSets.js';
import { deleteRoppoSet, replaceRoppoSet } from '../api/roppoSets.js';
import { useRoppoLibrary } from '../state/roppo.js';
import type { DownloadedLaw } from '@elaws/shared/types';
import { Icon } from './Icon.js';
import { Modal } from './Modal.js';

interface Props {
  open: boolean;
  set: RoppoSet;
  onClose: () => void;
  onDeleted?: () => void;
}

interface EditGroup {
  uuid: string;
  title: string;
  items: Array<{ uuid: string; lawTitle: string; lawId?: string; autoLatest?: boolean }>;
}

function latestRevision(laws: DownloadedLaw[], title: string): DownloadedLaw | undefined {
  const matches = laws.filter((law) => law.lawTitle === title);
  if (matches.length <= 1) return matches[0];
  const siblings = matches.map((law) => law.filename);
  return matches.find(
    (law) => computeRevisionStatus(law.filename, siblings) === 'current',
  ) ?? matches[0];
}

function RevisionBadge({ status }: { status: RevisionStatus | 'auto' }) {
  const cls =
    status === 'current' || status === 'auto'
      ? 'badge-accent'
      : status === 'past'
        ? 'badge-muted'
        : 'badge-warning';
  const label = status === 'auto' ? '自動最新' : REVISION_STATUS_LABEL[status];
  return <span className={`badge ${cls}`}>{label}</span>;
}

export function RoppoSetEditor({ open, set, onClose, onDeleted }: Props) {
  const queryClient = useQueryClient();
  const lib = useRoppoLibrary();
  const [name, setName] = useState(set.name);
  const [groups, setGroups] = useState<EditGroup[]>(() =>
    set.groups.map((g) => ({
      uuid: g.uuid,
      title: g.title,
      items: g.items.map((i) => ({
        uuid: i.uuid,
        lawTitle: i.lawTitle,
        lawId: i.lawId,
        autoLatest: i.autoLatest,
      })),
    })),
  );
  const [drafts, setDrafts] = useState<Record<string, string>>({});
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const libraryTitles = useMemo(() => new Set(lib.laws.map((l) => l.lawTitle)), [lib.laws]);

  if (set.readOnly) return null;

  function updateGroup(uuid: string, patch: Partial<EditGroup>) {
    setGroups((prev) => prev.map((g) => (g.uuid === uuid ? { ...g, ...patch } : g)));
  }

  function addGroup() {
    setGroups((prev) => [
      ...prev,
      { uuid: `new-${Date.now()}-${prev.length}`, title: '新しいグループ', items: [] },
    ]);
  }

  function removeGroup(uuid: string) {
    setGroups((prev) => prev.filter((g) => g.uuid !== uuid));
  }

  function addItem(group: EditGroup, lawTitle: string, lawId?: string, autoLatest = false) {
    const title = lawTitle.trim();
    if (!title) return;
    updateGroup(group.uuid, {
      items: [
        ...group.items,
        {
          uuid: `new-${Date.now()}-${group.items.length}`,
          lawTitle: title,
          lawId,
          autoLatest,
        },
      ],
    });
    setDrafts((prev) => ({ ...prev, [group.uuid]: '' }));
  }

  function addLaw(group: EditGroup) {
    const title = (drafts[group.uuid] ?? '').trim();
    if (!title) return;
    const law = latestRevision(lib.laws, title);
    addItem(group, law?.lawTitle ?? title, law?.filename);
  }

  async function remove() {
    if (!window.confirm(`セット「${set.name}」を削除しますか?\n法令そのものはライブラリに残ります。`)) return;
    setSaving(true);
    setError(null);
    try {
      await deleteRoppoSet(set.uuid);
      await queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
      (onDeleted ?? onClose)();
    } catch (e) {
      setError(String(e));
    } finally {
      setSaving(false);
    }
  }

  async function save() {
    setSaving(true);
    setError(null);
    try {
      await replaceRoppoSet(set.uuid, {
        name: name.trim() || set.name,
        groups: groups
          .filter((g) => g.title.trim())
          .map((g) => ({
            title: g.title.trim(),
            items: g.items.map((i) => ({
              lawTitle: i.lawTitle,
              lawId: i.autoLatest ? null : i.lawId ?? null,
              autoLatest: i.autoLatest === true,
            })),
          })),
      });
      await queryClient.invalidateQueries({ queryKey: ['roppoSets'] });
      onClose();
    } catch (e) {
      setError(String(e));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open={open} onClose={onClose} labelledBy="roppo-editor-title" testId="roppo-set-editor" className="max-w-2xl">
      <div className="dialog-header">
        <h2 id="roppo-editor-title" className="text-base font-bold text-ink">セットを編集</h2>
        <button type="button" onClick={onClose} className="icon-btn ml-auto" aria-label="閉じる"><Icon name="close" size={18} /></button>
      </div>
      <div className="min-h-0 flex-1 space-y-4 overflow-y-auto p-4">
        {error && <div className="rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger">{error}</div>}
        <label className="block">
          <span className="label">セット名</span>
          <input value={name} onChange={(e) => setName(e.target.value)} className="input" />
        </label>

        {groups.map((group) => (
          <section key={group.uuid} className="rounded-md border border-border p-3">
            <div className="flex items-center gap-2">
              <input
                value={group.title}
                onChange={(e) => updateGroup(group.uuid, { title: e.target.value })}
                className="input h-9 flex-1"
                aria-label="グループ名"
              />
              <button type="button" onClick={() => removeGroup(group.uuid)} className="icon-btn h-9 w-9 text-danger hover:bg-danger-soft hover:text-danger" aria-label="グループを削除">
                <Icon name="trash" size={15} />
              </button>
            </div>
            <ul className="mt-2 space-y-1">
              {group.items.map((item) => (
                <li key={item.uuid} className="flex items-center gap-2 rounded-md px-2 py-1 text-sm hover:bg-surface-muted">
                  <Icon name="book" size={14} className="text-accent" />
                  <span className="min-w-0 flex-1 truncate text-ink">{item.lawTitle}</span>
                  <button
                    type="button"
                    onClick={() => updateGroup(group.uuid, {
                      items: group.items.map((i) => i.uuid === item.uuid
                        ? { ...i, autoLatest: !i.autoLatest }
                        : i),
                    })}
                    className={`badge ${item.autoLatest ? 'badge-accent' : 'badge-muted'}`}
                    title="自動現行最新を使う"
                  >
                    {item.autoLatest ? '自動最新' : '自動'}
                  </button>
                  {!item.autoLatest && item.lawId && (() => {
                    const law = lib.laws.find((l) => l.filename === item.lawId);
                    if (!law) return null;
                    const siblings = lib.laws
                      .filter((l) => l.lawNum === law.lawNum)
                      .map((l) => l.filename);
                    return (
                      <RevisionBadge
                        status={computeRevisionStatus(law.filename, siblings)}
                      />
                    );
                  })()}
                  <button
                    type="button"
                    onClick={() => updateGroup(group.uuid, { items: group.items.filter((i) => i.uuid !== item.uuid) })}
                    className="icon-btn h-9 w-9 text-muted hover:text-danger"
                    aria-label={`${item.lawTitle} を削除`}
                  >
                    <Icon name="close" size={14} />
                  </button>
                </li>
              ))}
            </ul>
            <form
              onSubmit={(e) => { e.preventDefault(); addLaw(group); }}
              className="mt-2 flex gap-2"
            >
              <input
                list={`library-laws-${group.uuid}`}
                value={drafts[group.uuid] ?? ''}
                onChange={(e) => setDrafts((prev) => ({ ...prev, [group.uuid]: e.target.value }))}
                placeholder="法令名を入力して追加"
                className="input h-9 flex-1"
              />
              <datalist id={`library-laws-${group.uuid}`}>
                {[...libraryTitles].map((title) => <option key={title} value={title} />)}
              </datalist>
              <button type="submit" className="btn btn-secondary btn-sm">追加</button>
            </form>
            {(() => {
              const draft = (drafts[group.uuid] ?? '').trim();
              if (!draft) return null;
              const matches = lib.laws
                .filter((law) => law.lawTitle.includes(draft))
                .slice(0, 8);
              if (matches.length === 0) {
                return (
                  <p className="mt-1 text-xs text-muted">
                    ライブラリに無い法令は、開くときに e-Gov から取得します。
                  </p>
                );
              }
              return (
                <ul className="mt-1 space-y-0.5">
                  {matches.map((law) => {
                    const siblings = lib.laws
                      .filter((l) => l.lawNum === law.lawNum)
                      .map((l) => l.filename);
                    return (
                      <li key={law.filename}>
                        <button
                          type="button"
                          onClick={() => addItem(group, law.lawTitle, law.filename)}
                          className="flex w-full items-center gap-2 rounded px-2 py-1 text-left text-sm hover:bg-surface-muted"
                        >
                          <span className="min-w-0 flex-1 truncate text-ink">{law.lawTitle}</span>
                          <RevisionBadge
                            status={computeRevisionStatus(law.filename, siblings)}
                          />
                        </button>
                      </li>
                    );
                  })}
                </ul>
              );
            })()}
          </section>
        ))}

        <button type="button" onClick={addGroup} className="btn btn-ghost btn-sm">
          <Icon name="plus" size={15} />
          グループを追加
        </button>
      </div>
      <div className="flex justify-end gap-2 border-t border-border p-3">
        {!set.readOnly && (
          <button type="button" onClick={() => void remove()} disabled={saving} className="btn btn-ghost btn-sm mr-auto text-danger">
            <Icon name="trash" size={15} />
            セットを削除
          </button>
        )}
        <button type="button" onClick={onClose} className="btn btn-ghost btn-sm">取消</button>
        <button type="button" onClick={() => void save()} disabled={saving} className="btn btn-primary btn-sm">
          {saving ? '保存中…' : '保存'}
        </button>
      </div>
    </Modal>
  );
}
