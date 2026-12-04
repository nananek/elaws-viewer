// Regenerate web/icon-source/source.svg and the PNGs under web/public/.
// The mark is a simple book silhouette: no baked glyphs, so no font subset
// and no optical kerning to maintain.
//
// Usage (from web/):
//   pnpm add -D -w sharp   # one-off, removable after run
//   node icon-source/build.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import sharp from 'sharp';

const __dirname = dirname(fileURLToPath(import.meta.url));
const REPO_WEB = resolve(__dirname, '..');
const svg = readFileSync(resolve(__dirname, 'source.svg'), 'utf8');

const faviconPath = resolve(REPO_WEB, 'public', 'favicon.svg');
writeFileSync(faviconPath, svg);
console.log(`wrote ${faviconPath}`);

async function rasterize(name, px) {
  const out = resolve(REPO_WEB, 'public', name);
  await sharp(Buffer.from(svg), { density: 300 })
    .resize(px, px, { fit: 'contain' })
    .png()
    .toFile(out);
  console.log(`wrote ${out} (${px}x${px})`);
}

await rasterize('pwa-192.png', 192);
await rasterize('pwa-512.png', 512);
await rasterize('apple-touch-icon.png', 180);
