/* GVPL Nexus ERP — CSP-safe pre-paint UI theme initializer */
(function () {
  try {
    var raw = window.localStorage.getItem('gvpl_ui_theme_v1');
    if (!raw) return;
    var parsed = JSON.parse(raw);
    if (!parsed || parsed.uiTheme !== 'apple-glass') return;

    var colorMode = parsed.colorMode === 'dark' ? 'dark' : 'light';
    if (parsed.colorMode !== 'dark' && parsed.colorMode !== 'light') {
      try {
        var prefsRaw = window.localStorage.getItem('gvpl_web_prefs_v1');
        if (prefsRaw) {
          var prefs = JSON.parse(prefsRaw);
          if (prefs && prefs.themeMode === 'DARK') colorMode = 'dark';
        }
      } catch (_e) {
        // ignore secondary prefs read failure
      }
    }

    var root = document.documentElement;
    root.setAttribute('data-ui-theme', 'apple-glass');
    root.setAttribute('data-color-mode', colorMode);
    if (colorMode === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
  } catch (_err) {
    // Fallback cleanly to Default ERP Theme if storage is unavailable or malformed
  }
})();
