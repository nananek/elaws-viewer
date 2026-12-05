import { test, expect } from '@playwright/test';
import { execFileSync, spawn, type ChildProcess } from 'node:child_process';
import { mkdtempSync, rmSync, existsSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

/**
 * Real-backend end-to-end test of the unified change-feed.
 *
 * The other specs in this directory mock /api/events with a 204 because
 * `playwright.config.ts` only starts `vite preview` (no backend). This
 * spec builds and spawns the Go server, then exercises a mutation in one
 * BrowserContext and asserts it reaches a second context through the real
 * SSE stream — no mocks, no shared in-process state.
 *
 * Requires the Go toolchain. In CI, setup-go provides it. Local runs without
 * Go skip these two tests rather than failing the whole suite.
 */

const __dirname = dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = resolve(__dirname, '..', '..');
const WEB_DIST_INDEX = join(REPO_ROOT, 'web', 'dist', 'index.html');

function hasGo(): boolean {
  try {
    execFileSync('go', ['version'], { stdio: 'ignore' });
    return true;
  } catch {
    return false;
  }
}

const GO_AVAILABLE = hasGo();

let serverProc: ChildProcess | null = null;
let serverPort = 0;
let workDir = '';

test.describe.configure({ mode: 'serial', timeout: 180_000 });

async function waitForHealth(port: number): Promise<void> {
  const deadline = Date.now() + 30_000;
  while (Date.now() < deadline) {
    try {
      const res = await fetch(`http://127.0.0.1:${port}/api/health`);
      if (res.ok) return;
    } catch {
      // not up yet
    }
    await new Promise((r) => setTimeout(r, 300));
  }
  throw new Error('Go server did not become healthy in 30s');
}

test.describe('Realtime SSE sync across browser contexts (real backend)', () => {
  test.beforeAll(async () => {
    // The first `go build` can take longer than Playwright's default 30s hook
    // timeout on a cold module/build cache, especially on a fresh CI runner.
    test.setTimeout(180_000);
    if (!GO_AVAILABLE) return;
    if (!existsSync(WEB_DIST_INDEX)) {
      throw new Error(
        `web/dist/index.html missing — Playwright's webServer should have built it; ` +
          `if running manually: pnpm -C web exec vite build`,
      );
    }

    workDir = mkdtempSync(join(tmpdir(), 'elaws-sse-e2e-'));
    const bin = join(workDir, 'elaws');
    execFileSync('go', ['build', '-trimpath', '-o', bin, './cmd/elaws'], {
      cwd: join(REPO_ROOT, 'server'),
      stdio: 'inherit',
    });

    serverPort = 39000 + Math.floor(Math.random() * 1000);
    serverProc = spawn(bin, [], {
      env: {
        ...process.env,
        PORT: String(serverPort),
        HOST: '127.0.0.1',
        ELAWS_AUTH_DISABLED: '1',
        ELAWS_DATA_DIR: workDir,
        ELAWS_DB_PATH: join(workDir, 'cache.db'),
        ELAWS_WEB_DIR: join(REPO_ROOT, 'web', 'dist'),
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    });
    serverProc.stderr!.on('data', (chunk: Buffer) => {
      process.stderr.write(`[sse-e2e server stderr] ${chunk.toString()}`);
    });
    await waitForHealth(serverPort);
  });

  test.afterAll(async () => {
    if (serverProc) {
      const child = serverProc;
      serverProc = null;
      child.kill('SIGTERM');
      await new Promise<void>((resolveOnce) => {
        const done = () => resolveOnce();
        child.once('exit', done);
        setTimeout(() => {
          child.kill('SIGKILL');
          done();
        }, 2_000);
      });
    }
    if (workDir) rmSync(workDir, { recursive: true, force: true });
  });

  test('PUT /api/tabs from one context surfaces the tab in a second context via real SSE', async ({ browser }) => {
    test.skip(!GO_AVAILABLE, 'Go toolchain not available');
    const baseURL = `http://127.0.0.1:${serverPort}`;
    const ctxA = await browser.newContext({ baseURL });
    const ctxB = await browser.newContext({ baseURL });
    try {
      const pageA = await ctxA.newPage();
      const pageB = await ctxB.newPage();
      // Mount both pages so both EventSource connections are open.
      await pageA.goto('/');
      await pageB.goto('/');
      // The tab sheet is the only place open tabs are rendered now.
      await pageB.getByTestId('law-tabs-button').click();
      await expect(pageB.getByTestId('roppo-set-modal')).toBeVisible();

      // Initially neither context has any tabs.
      await expect(pageA.locator('[data-tab-law-id]')).toHaveCount(0);
      await expect(pageB.locator('[data-tab-law-id]')).toHaveCount(0);

      // Issue a tab-set PUT from inside pageA — no extra navigation needed,
      // and bypassing the Law.tsx open() flow keeps the test focused on
      // the SSE propagation itself.
      const putStatus = await pageA.evaluate(async () => {
        const res = await fetch('/api/tabs', {
          method: 'PUT',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({
            tabs: [{ lawId: 'SSE_SYNC_TEST', title: 'SSE 同期テスト' }],
          }),
        });
        return res.status;
      });
      expect(putStatus).toBe(200);

      // The PUT broadcast must reach pageB's EventSource → useTabs setState
      // → the tab sheet renders the new tab. Give it a generous timeout because
      // SSE has a heartbeat / debounce path before the DOM updates.
      await expect(pageB.locator('[data-tab-law-id="SSE_SYNC_TEST"]')).toBeVisible({
        timeout: 5_000,
      });
      await expect(pageB.locator('[data-tab-law-id="SSE_SYNC_TEST"]')).toContainText('SSE 同期テスト');
    } finally {
      await ctxA.close();
      await ctxB.close();
    }
  });

  test('a context does NOT see its own X-Client-Id echo over SSE (no infinite loop)', async ({ browser }) => {
    test.skip(!GO_AVAILABLE, 'Go toolchain not available');
    const baseURL = `http://127.0.0.1:${serverPort}`;
    const ctxA = await browser.newContext({ baseURL });
    try {
      const pageA = await ctxA.newPage();
      await pageA.goto('/');

      // Capture every change event pageA receives so we can detect echoes.
      const received: Array<{ resource: string; clientId: string | null }> = [];
      await pageA.exposeFunction('__capture', (e: { resource: string; clientId: string | null }) => {
        received.push(e);
      });
      await pageA.evaluate(() => {
        const es = new EventSource('/api/events');
        es.addEventListener('change', (e: MessageEvent<string>) => {
          try {
            const p = JSON.parse(e.data) as { resource: string; clientId: string | null };
            (window as unknown as { __capture: (p: unknown) => void }).__capture(p);
          } catch {
            /* ignore */
          }
        });
        const myId = 'self-echo-test-id';
        (window as unknown as { __myId: string }).__myId = myId;
      });

      const myId = await pageA.evaluate(
        () => (window as unknown as { __myId: string }).__myId,
      );

      await pageA.evaluate(async (id) => {
        await fetch('/api/tabs', {
          method: 'PUT',
          headers: { 'content-type': 'application/json', 'x-client-id': id },
          body: JSON.stringify({ tabs: [{ lawId: 'ECHO_TEST', title: 'echo' }] }),
        });
      }, myId);

      await pageA.waitForTimeout(500);

      const broadcasts = received.filter((e) => e.resource === 'tabs' && e.clientId === myId);
      expect(broadcasts).toHaveLength(1);
    } finally {
      await ctxA.close();
    }
  });
});
