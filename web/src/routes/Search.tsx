import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { useState, useEffect } from 'react';
import { searchGlobal } from '../api/search.js';

export function SearchPage() {
  const [q, setQ] = useState('');
  const [debounced, setDebounced] = useState('');

  useEffect(() => {
    const t = setTimeout(() => setDebounced(q.trim()), 250);
    return () => clearTimeout(t);
  }, [q]);

  const search = useQuery({
    queryKey: ['search', 'global', debounced],
    queryFn: () => searchGlobal(debounced),
    enabled: debounced.length >= 2,
  });

  return (
    <div className="mx-auto max-w-4xl px-4 py-8 sm:px-6">
      <h1 className="text-2xl font-bold text-ink">横断検索</h1>
      <p className="mt-1 text-base text-muted">ダウンロード済みの法令本文からキーワードを探します。</p>

      <form role="search" className="mt-6" onSubmit={(e) => e.preventDefault()}>
        <label htmlFor="global-query" className="label">キーワード</label>
        <input
          id="global-query"
          type="search"
          autoFocus
          value={q}
          onChange={(e) => setQ(e.target.value)}
          placeholder="2文字以上で入力"
          className="input"
        />
      </form>

      {search.isFetching && <p className="mt-4 text-base text-muted" role="status">検索中…</p>}

      {search.data && (
        <div className="mt-6">
          <p className="text-sm text-muted">{search.data.count} 件</p>
          {search.data.count === 0 ? (
            <div className="card mt-3 px-5 py-10 text-center text-base text-muted">
              一致する条文がありません。
            </div>
          ) : (
            <ul className="mt-3 space-y-3">
              {search.data.hits.map((h, i) => (
                <li key={`${h.lawId}-${i}`}>
                  <Link
                    to="/law/$lawId"
                    params={{ lawId: h.lawId }}
                    search={{ at: h.anchor, auto: undefined }}
                    className="card block px-5 py-4 hover:border-accent hover:bg-accent-soft/30"
                  >
                    <div className="mb-1 flex flex-wrap gap-x-3 gap-y-1 text-sm text-muted">
                      <span className="font-medium text-ink">{h.lawTitle}</span>
                      <span>{h.anchor}</span>
                    </div>
                    <div
                      className="text-base leading-relaxed text-ink [&_mark]:rounded [&_mark]:bg-accent-soft [&_mark]:px-0.5"
                      dangerouslySetInnerHTML={{ __html: h.snippet }}
                    />
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
