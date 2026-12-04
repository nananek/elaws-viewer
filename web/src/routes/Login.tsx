import { useState } from 'react';
import { Icon } from '../components/Icon.js';
import { useAuth } from '../state/auth.js';

export function LoginPage() {
  const login = useAuth((s) => s.login);
  const error = useAuth((s) => s.error);
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setSubmitting(true);
    try {
      await login(username.trim(), password);
    } catch {
      // The store already holds the message.
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="min-h-screen bg-bg px-4 py-12 sm:px-6">
      <div className="mx-auto flex min-h-[calc(100vh-6rem)] max-w-md flex-col justify-center">
        <header className="mb-8">
          <div className="mb-4 flex items-center gap-2 text-accent">
            <span className="grid h-9 w-9 place-items-center rounded-md bg-accent text-white">
              <Icon name="book" size={20} />
            </span>
            <span className="text-sm font-semibold tracking-wide">elaws-viewer</span>
          </div>
          <h1 className="text-3xl font-bold text-ink">ログイン</h1>
          <p className="mt-2 text-base text-muted">
            個人用の法令ビューアです。ユーザー名とパスワードを入力してください。
          </p>
        </header>

        <form
          onSubmit={onSubmit}
          className="card space-y-5 p-6"
          aria-label="ログインフォーム"
        >
          <div>
            <label htmlFor="username" className="label">ユーザー名</label>
            <input
              id="username"
              name="username"
              type="text"
              className="input"
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              required
              autoFocus
            />
          </div>

          <div>
            <label htmlFor="password" className="label">パスワード</label>
            <div className="relative">
              <input
                id="password"
                name="password"
                type={showPassword ? 'text' : 'password'}
                className="input pr-14"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                autoComplete="current-password"
                autoCapitalize="none"
                spellCheck={false}
                required
                enterKeyHint="done"
              />
              <button
                type="button"
                onClick={() => setShowPassword((v) => !v)}
                className="absolute inset-y-0 right-0 inline-flex w-12 items-center justify-center rounded-r-md text-muted hover:text-ink"
                aria-label={showPassword ? 'パスワードを隠す' : 'パスワードを表示'}
                aria-pressed={showPassword}
              >
                <Icon name={showPassword ? 'eye-off' : 'eye'} size={20} />
              </button>
            </div>
          </div>

          {error && (
            <div
              role="alert"
              className="rounded-md border border-[#e3bdb8] bg-danger-soft px-3 py-2 text-sm text-danger"
            >
              {error}
            </div>
          )}

          <button type="submit" className="btn btn-primary w-full" disabled={submitting}>
            {submitting ? '確認中…' : 'ログイン'}
          </button>
        </form>

        <p className="mt-8 text-center text-sm text-muted">
          認証情報はサーバーの <code className="font-mono text-[0.875rem]">.env</code> で管理されます。
        </p>
      </div>
    </main>
  );
}
