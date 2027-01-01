import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {
  DEFAULT_UI_THEME_PREFERENCE,
  UI_THEME_STORAGE_KEY,
  applyUiThemeAttributesToRoot,
  hasPendingThemeChange,
  loadUiThemePreference,
  normalizeUiThemePreference,
  saveUiThemePreference,
  syncColorModeWithActiveGlassTheme,
  triggerCleanAppRestart,
} from '../src/lib/themeManager';

function findDesktopWebRoot(): string {
  let cur = process.cwd();
  for (let i = 0; i < 6; i += 1) {
    if (fs.existsSync(path.join(cur, 'src/lib/themeManager.ts'))) return cur;
    const nested = path.join(cur, 'desktop-web');
    if (fs.existsSync(path.join(nested, 'src/lib/themeManager.ts'))) return nested;
    const parent = path.dirname(cur);
    if (parent === cur) break;
    cur = parent;
  }
  throw new Error(`Could not locate desktop-web root from ${process.cwd()}`);
}

const WEB_ROOT = findDesktopWebRoot();

function createMockRoot(): HTMLElement {
  const attrs = new Map<string, string>();
  return {
    setAttribute(k: string, v: string) {
      attrs.set(k, v);
    },
    getAttribute(k: string) {
      return attrs.get(k) ?? null;
    },
    removeAttribute(k: string) {
      attrs.delete(k);
    },
  } as unknown as HTMLElement;
}

function withMockStorage(initial: Record<string, string>, fn: (store: Map<string, string>) => void): void {
  const store = new Map<string, string>(Object.entries(initial));
  const prevWindow = (globalThis as { window?: unknown }).window;
  (globalThis as { window: unknown }).window = {
    localStorage: {
      getItem: (k: string) => (store.has(k) ? store.get(k)! : null),
      setItem: (k: string, v: string) => {
        store.set(k, String(v));
      },
      removeItem: (k: string) => {
        store.delete(k);
      },
    },
  };
  try {
    fn(store);
  } finally {
    if (prevWindow === undefined) {
      delete (globalThis as { window?: unknown }).window;
    } else {
      (globalThis as { window?: unknown }).window = prevWindow;
    }
  }
}

test('normalizeUiThemePreference defaults cleanly to Default ERP Theme on invalid input', () => {
  assert.deepEqual(normalizeUiThemePreference(null), DEFAULT_UI_THEME_PREFERENCE);
  assert.deepEqual(
    normalizeUiThemePreference({ uiTheme: 'unknown' as 'default', colorMode: 'dark' }),
    { uiTheme: 'default', colorMode: 'dark' }
  );
  assert.deepEqual(
    normalizeUiThemePreference({ uiTheme: 'apple-glass', colorMode: 'dark' }),
    { uiTheme: 'apple-glass', colorMode: 'dark' }
  );
  assert.deepEqual(
    normalizeUiThemePreference({ uiTheme: 'apple-glass', colorMode: 'invalid' as 'light' }, 'dark'),
    { uiTheme: 'apple-glass', colorMode: 'dark' }
  );
});

test('loadUiThemePreference, saveUiThemePreference, and root attribute sync isolate default theme', () => {
  withMockStorage({}, (store) => {
    assert.deepEqual(loadUiThemePreference(), { uiTheme: 'default', colorMode: 'light' });

    // Save Apple / Linear Glass UI (Dark Mode)
    saveUiThemePreference({ uiTheme: 'apple-glass', colorMode: 'dark' });
    assert.equal(
      store.get(UI_THEME_STORAGE_KEY),
      JSON.stringify({ uiTheme: 'apple-glass', colorMode: 'dark' })
    );
    assert.deepEqual(loadUiThemePreference(), { uiTheme: 'apple-glass', colorMode: 'dark' });

    // Apply to root & verify header quick-toggle sync
    const root = createMockRoot();
    applyUiThemeAttributesToRoot({ uiTheme: 'apple-glass', colorMode: 'dark' }, root);
    assert.equal(root.getAttribute('data-ui-theme'), 'apple-glass');
    assert.equal(root.getAttribute('data-color-mode'), 'dark');

    syncColorModeWithActiveGlassTheme(false, root);
    assert.equal(root.getAttribute('data-color-mode'), 'light');
    assert.deepEqual(loadUiThemePreference(), { uiTheme: 'apple-glass', colorMode: 'light' });

    // Instant failsafe rollback to Default ERP Theme removes storage key & attributes
    saveUiThemePreference({ uiTheme: 'default', colorMode: 'light' });
    applyUiThemeAttributesToRoot({ uiTheme: 'default', colorMode: 'light' }, root);
    assert.equal(store.has(UI_THEME_STORAGE_KEY), false);
    assert.equal(root.getAttribute('data-ui-theme'), null);
    assert.equal(root.getAttribute('data-color-mode'), null);

    // Quick toggle does nothing to root when Default ERP Theme is active
    syncColorModeWithActiveGlassTheme(true, root);
    assert.equal(root.getAttribute('data-ui-theme'), null);
    assert.equal(root.getAttribute('data-color-mode'), null);
  });
});

test('hasPendingThemeChange and triggerCleanAppRestart behave accurately', () => {
  assert.equal(
    hasPendingThemeChange(
      { uiTheme: 'default', colorMode: 'light' },
      { uiTheme: 'default', colorMode: 'dark' }
    ),
    false
  );
  assert.equal(
    hasPendingThemeChange(
      { uiTheme: 'default', colorMode: 'light' },
      { uiTheme: 'apple-glass', colorMode: 'light' }
    ),
    true
  );
  assert.equal(
    hasPendingThemeChange(
      { uiTheme: 'apple-glass', colorMode: 'light' },
      { uiTheme: 'apple-glass', colorMode: 'dark' }
    ),
    true
  );
  assert.equal(
    hasPendingThemeChange(
      { uiTheme: 'apple-glass', colorMode: 'dark' },
      { uiTheme: 'apple-glass', colorMode: 'dark' }
    ),
    false
  );

  let restarted = false;
  triggerCleanAppRestart(() => {
    restarted = true;
  });
  assert.equal(restarted, true);
});

test('Apple Glass stylesheet, CSP-safe boot loader, and Settings component pass structural & emoji-free self-audit', () => {
  const indexHtml = fs.readFileSync(path.join(WEB_ROOT, 'index.html'), 'utf8');
  const bootJs = fs.readFileSync(path.join(WEB_ROOT, 'public/theme-boot.js'), 'utf8');
  const glassCss = fs.readFileSync(path.join(WEB_ROOT, 'src/styles/appleGlassTheme.css'), 'utf8');
  const cardTsx = fs.readFileSync(path.join(WEB_ROOT, 'src/components/AppearanceThemeCard.tsx'), 'utf8');

  // CSP-safe external boot script in index.html
  assert.match(indexHtml, /<script src="\.\/theme-boot\.js"><\/script>/);
  assert.match(bootJs, /gvpl_ui_theme_v1/);
  assert.match(bootJs, /data-ui-theme/);
  assert.match(bootJs, /data-color-mode/);

  // Strictly scoped CSS + Safari -webkit-backdrop-filter + fallback + print + reduced-motion
  assert.match(glassCss, /html\[data-ui-theme="apple-glass"\]\[data-color-mode="light"\]/);
  assert.match(glassCss, /html\[data-ui-theme="apple-glass"\]\[data-color-mode="dark"\]/);
  assert.match(glassCss, /#2563EB/);
  assert.match(glassCss, /backdrop-filter:\s*blur\(16px\)/);
  assert.match(glassCss, /-webkit-backdrop-filter:\s*blur\(16px\)/);
  assert.match(glassCss, /@supports not \(\(backdrop-filter: blur\(16px\)\) or \(-webkit-backdrop-filter: blur\(16px\)\)\)/);
  assert.match(glassCss, /@media \(prefers-reduced-motion: reduce\)/);
  assert.match(glassCss, /@media print/);
  assert.match(glassCss, /font-variant-numeric:\s*tabular-nums/);

  // Zero Unicode emojis in new UI files
  const emojiRegex = /[\u{1F300}-\u{1FAFF}\u{2600}-\u{27BF}]/u;
  assert.equal(emojiRegex.test(cardTsx), false);
  assert.equal(emojiRegex.test(glassCss), false);
  assert.equal(emojiRegex.test(bootJs), false);
});
