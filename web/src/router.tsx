import { useEffect, useState } from 'react';
import {
  createRouter,
  createRootRoute,
  createRoute,
  Outlet,
  Link,
  RouterProvider,
} from '@tanstack/react-router';
import { HomePage } from './routes/Home.js';
import { LawPage } from './routes/Law.js';
import { SearchPage } from './routes/Search.js';
import { BookmarksPage } from './routes/Bookmarks.js';
import { TagsPage } from './routes/Tags.js';
import { SettingsPage } from './routes/Settings.js';
import { ShortcutHelp } from './components/ShortcutHelp.js';
import { UpdateBanner } from './components/UpdateBanner.js';
import { GlobalLawSearchModal } from './components/GlobalLawSearchModal.js';
import { AddLawModal } from './components/AddLawModal.js';
import { RoppoSetModal } from './components/RoppoSetModal.js';
import { Icon } from './components/Icon.js';
import { useRoppoBootstrap } from './state/roppo.js';

const NAV = [
  { to: '/', label: '法令一覧', icon: 'book' as const },
  { to: '/search', label: '横断検索', icon: 'search' as const },
  { to: '/bookmarks', label: 'ブックマーク', icon: 'bookmark' as const },
  { to: '/tags', label: 'タグ', icon: 'tag' as const },
  { to: '/settings', label: '設定', icon: 'settings' as const },
];

const rootRoute = createRootRoute({
  component: function RootLayout() {
    useRoppoBootstrap();
    const [searchOpen, setSearchOpen] = useState(false);
    const [tabsOpen, setTabsOpen] = useState(false);
    const [searchSeed, setSearchSeed] = useState('');
    const [searchAllScope, setSearchAllScope] = useState(false);
    const [addOpen, setAddOpen] = useState<{ initialQuery: string } | null>(null);

    // `?` opens the global law-name search modal when no input is focused.
    useEffect(() => {
      function onKey(e: KeyboardEvent) {
        if (e.metaKey || e.ctrlKey || e.altKey) return;
        if (e.defaultPrevented) return;
        const t = e.target as HTMLElement | null;
        const inField =
          t &&
          (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable);
        if (e.key === '?' && !inField && !document.querySelector('dialog[open]')) {
          e.preventDefault();
          setSearchSeed('');
          setSearchAllScope(false);
          setSearchOpen(true);
        }
      }
      window.addEventListener('keydown', onKey);
      return () => window.removeEventListener('keydown', onKey);
    }, []);

    return (
      <div className="flex h-screen flex-col overflow-hidden bg-bg">
        <UpdateBanner />
        <header className="shrink-0 border-b border-border bg-surface">
          <div className="mx-auto flex min-h-16 max-w-6xl items-center gap-3 px-3 py-2 sm:gap-4 sm:px-6">
            <Link to="/" className="flex shrink-0 items-center gap-2 text-ink">
              <span className="grid h-9 w-9 place-items-center rounded-md bg-accent text-white">
                <Icon name="book" size={20} />
              </span>
              <span className="hidden text-base font-bold tracking-tight sm:inline">
                elaws-viewer
              </span>
            </Link>

            <nav
              aria-label="メインナビゲーション"
              className="flex min-w-0 flex-1 items-center gap-1 overflow-x-auto py-1"
            >
              {NAV.map((item) => (
                <Link
                  key={item.to}
                  to={item.to}
                  className="inline-flex shrink-0 items-center gap-1.5 rounded-md px-2.5 py-2 text-sm font-medium text-muted hover:bg-surface-muted hover:text-ink"
                  activeProps={{ className: 'bg-accent-soft text-accent-strong' }}
                  activeOptions={{ exact: item.to === '/' }}
                >
                  <Icon name={item.icon} size={16} />
                  <span>{item.label}</span>
                </Link>
              ))}
            </nav>

            <button
              type="button"
              onClick={() => { setSearchSeed(''); setSearchAllScope(false); setSearchOpen(true); }}
              className="btn btn-secondary btn-sm shrink-0"
              title="法令を検索 ( ? )"
              aria-label="法令を検索"
              data-testid="global-search-button"
            >
              <Icon name="search" size={16} />
              <span className="sm:hidden">法令検索</span>
              <span className="hidden sm:inline">法令を検索</span>
            </button>
            <button
              type="button"
              onClick={() => setTabsOpen(true)}
              className="btn btn-secondary btn-sm shrink-0"
              title="六法セットのタブ一覧"
              aria-label="タブ"
              data-testid="law-tabs-button"
            >
              <Icon name="list" size={16} />
              <span className="hidden md:inline">タブ</span>
            </button>
          </div>
        </header>

        <main className="min-h-0 flex-1 overflow-y-auto">
          <Outlet />
        </main>

        <ShortcutHelp />
        <RoppoSetModal
          open={tabsOpen}
          onClose={() => setTabsOpen(false)}
          onSearchAll={(q) => {
            setTabsOpen(false);
            setSearchSeed(q);
            setSearchAllScope(true);
            setSearchOpen(true);
          }}
        />
        <GlobalLawSearchModal
          open={searchOpen}
          onClose={() => setSearchOpen(false)}
          initialQuery={searchSeed}
          initialScope={searchAllScope ? 'all' : 'set'}
          onRemoteHit={(_lawId, title) => setAddOpen({ initialQuery: title })}
        />
        <AddLawModal
          open={addOpen !== null}
          initialQuery={addOpen?.initialQuery ?? ''}
          onClose={() => setAddOpen(null)}
        />
      </div>
    );
  },
});

const homeRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/',
  component: HomePage,
});

const lawRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/law/$lawId',
  component: LawPage,
  validateSearch: (search): { at?: string; auto?: boolean } => ({
    at: typeof search.at === 'string' ? search.at : undefined,
    auto: search.auto === true || search.auto === '1' || search.auto === 'true'
      ? true
      : undefined,
  }),
});

const searchRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/search',
  component: SearchPage,
});

const bookmarksRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/bookmarks',
  component: BookmarksPage,
});

const tagsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/tags',
  component: TagsPage,
});

const settingsRoute = createRoute({
  getParentRoute: () => rootRoute,
  path: '/settings',
  component: SettingsPage,
});

const routeTree = rootRoute.addChildren([
  homeRoute,
  lawRoute,
  searchRoute,
  bookmarksRoute,
  tagsRoute,
  settingsRoute,
]);

export const router = createRouter({
  routeTree,
  defaultPreload: 'intent',
});

declare module '@tanstack/react-router' {
  interface Register {
    router: typeof router;
  }
}

export function AppRouter() {
  return <RouterProvider router={router} />;
}
