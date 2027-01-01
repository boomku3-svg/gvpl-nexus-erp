import { build } from 'esbuild';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const projectRoot = path.resolve(__dirname, '..');

function collectTestFiles(dir) {
  if (!fs.existsSync(dir)) return [];
  const results = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...collectTestFiles(full));
    } else if (entry.isFile() && entry.name.endsWith('.test.ts')) {
      results.push(full);
    }
  }
  return results;
}

const testFiles = [
  ...collectTestFiles(path.join(projectRoot, 'tests')),
  ...collectTestFiles(path.join(projectRoot, 'src')),
].sort((a, b) => path.relative(projectRoot, a).localeCompare(path.relative(projectRoot, b)));

if (testFiles.length === 0) {
  console.error('No *.test.ts files found in desktop-web/tests or desktop-web/src.');
  process.exit(1);
}

const tempDir = fs.mkdtempSync(path.join(os.tmpdir(), 'gvpl-web-tests-'));

try {
  const outFiles = [];
  for (const entry of testFiles) {
    const relSlug = path.relative(projectRoot, entry).replace(/[^A-Za-z0-9._-]+/g, '_').replace(/\.ts$/, '');
    const outfile = path.join(tempDir, `${relSlug}.mjs`);
    await build({
      entryPoints: [entry],
      bundle: true,
      platform: 'node',
      format: 'esm',
      loader: { '.png': 'dataurl' },
      outfile,
      logLevel: 'silent',
    });
    outFiles.push(outfile);
  }

  const run = spawnSync(process.execPath, ['--test', ...outFiles], {
    cwd: projectRoot,
    stdio: 'inherit',
  });

  if (run.error) {
    console.error(run.error);
    process.exit(1);
  }
  process.exit(run.status ?? 1);
} finally {
  fs.rmSync(tempDir, { recursive: true, force: true });
}
