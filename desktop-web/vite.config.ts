import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import fs from 'fs';
import path from 'path';

function gvplDynamicSwCachePlugin() {
  return {
    name: 'gvpl-dynamic-sw-cache',
    closeBundle() {
      const distSwPath = path.resolve(__dirname, 'dist', 'sw.js');
      if (!fs.existsSync(distSwPath)) return;
      let version = '0.0.0';
      try {
        const pkg = JSON.parse(fs.readFileSync(path.resolve(__dirname, 'package.json'), 'utf8'));
        if (pkg && typeof pkg.version === 'string' && pkg.version.trim()) {
          version = pkg.version.trim();
        }
      } catch {
        // fallback version
      }
      const buildTag = String(process.env.VITE_APP_BUILD || '').trim();
      const stamp = new Date().toISOString().replace(/[^0-9]/g, '').slice(0, 14);
      const token = buildTag ? `v${version}-b${buildTag}-${stamp}` : `v${version}-${stamp}`;
      const raw = fs.readFileSync(distSwPath, 'utf8');
      fs.writeFileSync(distSwPath, raw.replace(/__GVPL_SW_BUILD__/g, token), 'utf8');
    },
  };
}

export default defineConfig({
  plugins: [react(), gvplDynamicSwCachePlugin()],
  base: './',
  build: {
    outDir: 'dist',
    target: 'es2020',
    assetsInlineLimit: 4096,
    sourcemap: false,
    chunkSizeWarningLimit: 900,
    rollupOptions: {
      output: {
        manualChunks: {
          react: ['react', 'react-dom'],
          firebase: ['firebase/app', 'firebase/auth', 'firebase/firestore'],
          icons: ['lucide-react'],
          qr: ['jsqr'],
        },
      },
    },
  },
});
