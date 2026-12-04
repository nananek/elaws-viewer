import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { fetchTags, updateTagTitle } from '../api/tags.js';
import { STYLE_MAP } from '@elaws/shared/styles';

const COLOR_BY_TYPE: Record<number, string> = {
  0: STYLE_MAP[0]!.hex,
  1: STYLE_MAP[1]!.hex,
  2: STYLE_MAP[2]!.hex,
  3: STYLE_MAP[3]!.hex,
  4: STYLE_MAP[4]!.hex,
  5: STYLE_MAP[11]!.hex,
  6: '#9aa0a6',
  7: '#b4b2af',
};

export function TagsPage() {
  const queryClient = useQueryClient();
  const tagsQ = useQuery({ queryKey: ['tags'], queryFn: () => fetchTags() });
  const [editing, setEditing] = useState<number | null>(null);
  const [draft, setDraft] = useState('');

  const updateMutation = useMutation({
    mutationFn: ({ tagNumber, title }: { tagNumber: number; title: string }) =>
      updateTagTitle(tagNumber, title),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['tags'] });
      setEditing(null);
      setDraft('');
    },
  });

  return (
    <div className="mx-auto max-w-3xl px-4 py-8 sm:px-6">
      <h1 className="text-2xl font-bold text-ink">タグ</h1>
      <p className="mt-1 text-base text-muted">条文の位置に付ける分類です。8 つ固定で名前を変更できます。</p>

      <ul className="mt-6 divide-y divide-border rounded-md border border-border bg-surface">
        {tagsQ.data?.tagEntities.map((t) => (
          <li key={t.tagNumber} className="flex flex-wrap items-center gap-3 px-4 py-3">
            <span
              className="h-5 w-5 shrink-0 rounded-full ring-1 ring-black/10"
              style={{ background: COLOR_BY_TYPE[t.colorType] ?? '#888' }}
              aria-hidden="true"
            />
            <span className="w-10 shrink-0 font-mono text-sm text-muted">#{t.tagNumber}</span>
            {editing === t.tagNumber ? (
              <form
                className="flex min-w-0 flex-1 flex-wrap items-center gap-2"
                onSubmit={(e) => {
                  e.preventDefault();
                  updateMutation.mutate({ tagNumber: t.tagNumber, title: draft });
                }}
              >
                <label htmlFor={`tag-${t.tagNumber}`} className="sr-only">タグ名</label>
                <input
                  id={`tag-${t.tagNumber}`}
                  autoFocus
                  value={draft}
                  onChange={(e) => setDraft(e.target.value)}
                  className="input max-w-xs"
                />
                <button type="submit" className="btn btn-primary btn-sm">保存</button>
                <button
                  type="button"
                  onClick={() => { setEditing(null); setDraft(''); }}
                  className="btn btn-ghost btn-sm"
                >
                  取消
                </button>
              </form>
            ) : (
              <>
                <span className="min-w-0 flex-1 font-medium text-ink">{t.title}</span>
                <button
                  type="button"
                  onClick={() => { setEditing(t.tagNumber); setDraft(t.title); }}
                  className="btn btn-secondary btn-sm"
                >
                  名前変更
                </button>
              </>
            )}
          </li>
        ))}
      </ul>
    </div>
  );
}
