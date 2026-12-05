// Regenerate the Android asset from the shared official 六法 lists.
// Run with: pnpm --filter @elaws/shared run export:roppo
import { writeFileSync } from 'node:fs';
import { BUILTIN_SETS, activeRoppoEdition } from '../src/roppoSets.ts';

const edition = activeRoppoEdition();
const sets = BUILTIN_SETS.map((def, order) => ({
  slug: def.id,
  name: `${def.name}（${edition.label}）`,
  order,
  groups: def.categories.map((category) => ({
    title: category.title,
    items: category.laws.map((lawTitle) => ({ lawTitle })),
  })),
}));

const out = new URL('../../android/app/src/main/assets/roppo-sets.json', import.meta.url);
writeFileSync(out, `${JSON.stringify({ sets }, null, 2)}\n`);
console.log(`wrote ${sets.length} sets to ${out.pathname}`);
