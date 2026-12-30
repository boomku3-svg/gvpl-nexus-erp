#!/usr/bin/env node
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const repoRoot = path.resolve(__dirname, '..');
const distDir = path.resolve(repoRoot, 'desktop-web', 'dist', 'assets');
const maxEntryGzipKb = Number(process.env.GVPL_MAX_ENTRY_GZIP_KB || 850);
const maxCssGzipKb = Number(process.env.GVPL_MAX_CSS_GZIP_KB || 40);

if (!fs.existsSync(distDir)) {
  console.error(`Bundle directory missing: ${distDir}. Run npm --prefix desktop-web run build first.`);
  process.exit(1);
}

const files = fs.readdirSync(distDir);
let largestJs = { file: '', gzipKb: 0 };
let totalJsGzipKb = 0;
let totalCssGzipKb = 0;

for (const name of files) {
  const full = path.join(distDir, name);
  if (!fs.statSync(full).isFile()) continue;
  const buf = fs.readFileSync(full);
  const gzipKb = zlib.gzipSync(buf, { level: 6 }).length / 1024;
  if (name.endsWith('.js')) {
    totalJsGzipKb += gzipKb;
    if (gzipKb > largestJs.gzipKb) {
      largestJs = { file: name, gzipKb };
    }
  } else if (name.endsWith('.css')) {
    totalCssGzipKb += gzipKb;
  }
}

console.log(
  JSON.stringify(
    {
      largestJsChunk: largestJs.file,
      largestJsGzipKb: Number(largestJs.gzipKb.toFixed(1)),
      totalJsGzipKb: Number(totalJsGzipKb.toFixed(1)),
      totalCssGzipKb: Number(totalCssGzipKb.toFixed(1)),
      budgets: { maxEntryGzipKb, maxCssGzipKb },
    },
    null,
    2
  )
);

if (largestJs.gzipKb > maxEntryGzipKb) {
  console.error(
    `FAIL: Largest JS chunk ${largestJs.file} (${largestJs.gzipKb.toFixed(1)} kB gzip) exceeds budget ${maxEntryGzipKb} kB.`
  );
  process.exit(1);
}
if (totalCssGzipKb > maxCssGzipKb) {
  console.error(
    `FAIL: Total CSS (${totalCssGzipKb.toFixed(1)} kB gzip) exceeds budget ${maxCssGzipKb} kB.`
  );
  process.exit(1);
}
console.log('Bundle budget check passed.');
