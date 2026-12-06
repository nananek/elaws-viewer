import { useQuery } from '@tanstack/react-query';
import { useParams, useSearch } from '@tanstack/react-router';
import { useEffect, useMemo, useState } from 'react';
import { fetchLawBody, downloadLaw } from '../api/laws.js';
import { LawViewer } from '../components/LawViewer/LawViewer.js';
import { useTabs } from '../state/tabs.js';
import { saveRecentLaw } from '../state/recent.js';

export function LawPage() {
  const { lawId } = useParams({ from: '/law/$lawId' });
  const { auto } = useSearch({ from: '/law/$lawId' });
  const [downloading, setDownloading] = useState(false);
  const [retryToken, setRetryToken] = useState(0);

  const query = useQuery({
    queryKey: ['lawBody', lawId, retryToken],
    queryFn: () => fetchLawBody(lawId),
    retry: false,
  });

  // Auto-prompt download if 404
  const notDownloaded = useMemo(() => {
    const err = query.error as Error | undefined;
    return Boolean(err && /^404/.test(err.message));
  }, [query.error]);

  useEffect(() => {
    if (!notDownloaded || downloading) return;
    void (async () => {
      setDownloading(true);
      try {
        await downloadLaw(lawId);
        setRetryToken((n) => n + 1);
      } catch (e) {
        console.error(e);
      } finally {
        setDownloading(false);
      }
    })();
  }, [notDownloaded, downloading, lawId]);

  // Register this law in the tabs store once we have a title.
  // Wait for server-tab hydrate so that the cold-start GET /api/tabs
  // doesn't overwrite a tab we just opened locally (race fix).
  const tabsHydrated = useTabs((s) => s.hydrated);
  useEffect(() => {
    if (!query.data || !tabsHydrated) return;
    useTabs.getState().open({ lawId, title: query.data.lawTitle });
    saveRecentLaw(query.data.lawId, query.data.lawTitle);
  }, [lawId, query.data, tabsHydrated]);

  if (query.isLoading) return <div className="p-6 text-base text-muted">読み込み中…</div>;
  if (downloading) {
    return (
      <div className="p-6 text-base text-muted">
        e-Gov 法令API から取得中… ({lawId})
      </div>
    );
  }
  if (query.error && !notDownloaded) {
    return (
      <div className="p-6 text-base text-danger">
        エラー: {String(query.error)}
      </div>
    );
  }
  if (!query.data) return null;

  return <LawViewer key={query.data.lawId} body={query.data} auto={auto === true} />;
}
