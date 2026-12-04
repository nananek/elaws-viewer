# PWA icon source

`source.svg` is the master. It is a simple book silhouette on the deep-green
accent background. There is no text or baked Japanese glyph, so no font
subset is needed and there is no optical kerning to tune.

## Regenerate

```bash
cd web
pnpm add -D -w sharp   # one-off devDependency, removable after the run
node icon-source/build.mjs
```

The script writes `web/public/favicon.svg`, `pwa-192.png`, `pwa-512.png`,
and `apple-touch-icon.png`.

`rsvg-convert` also works against `source.svg`:

```bash
cd web/public
rsvg-convert -w 192 -h 192 ../icon-source/source.svg -o pwa-192.png
rsvg-convert -w 512 -h 512 ../icon-source/source.svg -o pwa-512.png
rsvg-convert -w 180 -h 180 ../icon-source/source.svg -o apple-touch-icon.png
```
