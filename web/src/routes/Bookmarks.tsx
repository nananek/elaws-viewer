import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { deleteBookmark, fetchBookmarks } from '../api/bookmarks.js';
import { fetchLaws } from '../api/laws.js';
import { Icon } from '../components/Icon.js';

export function BookmarksPage() {
  const queryClient = useQueryClient();
  const bookmarksQ = useQuery({ queryKey: ['bookmarks'], queryFn: () => fetchBookmarks() });
  const lawsQ = useQuery({ queryKey: ['laws'], queryFn: fetchLaws });

  const delMutation = useMutation({
    mutationFn: deleteBookmark,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['bookmarks'] });
    },
  });

  const lawIdByLawNum = new Map<string, { lawId: string; lawTitle: string }>();
  for (const l of lawsQ.data?.laws ?? []) {
    lawIdByLawNum.set(l.lawNum, { lawId: l.filename, lawTitle: l.lawTitle });
  }

  const groups = new Map<string, any[]>();
  for (const b of bookmarksQ.data?.bookmarks ?? []) {
    const arr = groups.get(b.lawNo) ?? [];
    arr.push(b);
    groups.set(b.lawNo, arr);
  }

  return (
    <div className="mx-auto max-w-4xl px-4 py-8 sm:px-6">
      <h1 className="text-2xl font-bold text-ink">ブックマーク</h1>
      <p className="mt-1 text-base text-muted">条文の位置を保存して、あとからすぐ開けます。</p>

      {bookmarksQ.isLoading && <p className="mt-6 text-base text-muted" role="status">読み込み中…</p>}

      {bookmarksQ.data && bookmarksQ.data.count === 0 && (
        <div className="card mt-6 px-5 py-10 text-center">
          <span className="mx-auto mb-3 grid h-11 w-11 place-items-center rounded-full bg-accent-soft text-accent">
            <Icon name="bookmark" size={22} />
          </span>
          <p className="text-base text-muted">まだブックマークがありません。</p>
        </div>
      )}

      <div className="mt-6 space-y-8">
        {Array.from(groups).map(([lawNo, items]) => {
          const law = lawIdByLawNum.get(lawNo);
          return (
            <section key={lawNo}>
              <h2 className="mb-3 text-lg font-semibold text-ink">{law?.lawTitle ?? lawNo}</h2>
              <ul className="divide-y divide-border rounded-md border border-border bg-surface">
                {items.map((b) => (
                  <li key={b.uuid} className="flex items-center gap-2 px-2">
                    {law ? (
                      <Link
                        to="/law/$lawId"
                        params={{ lawId: law.lawId }}
                        search={{ at: b.anchor, auto: undefined }}
                        className="min-w-0 flex-1 rounded-md px-3 py-3 hover:bg-surface-muted"
                      >
                        <span className="mr-2 text-sm text-muted">{b.anchor}</span>
                        <span className="font-medium text-ink">{b.title}</span>
                        {b.notes && <span className="ml-2 text-sm text-muted">— {b.notes}</span>}
                      </Link>
                    ) : (
                      <span className="min-w-0 flex-1 px-3 py-3 text-sm text-muted">
                        {b.anchor} {b.title}
                      </span>
                    )}
                    <button
                      type="button"
                      onClick={() => delMutation.mutate(b.uuid)}
                      className="btn btn-ghost btn-sm shrink-0 text-danger hover:bg-danger-soft hover:text-danger"
                    >
                      削除
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
      </div>
    </div>
  );
}
