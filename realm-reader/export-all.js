#!/usr/bin/env node
/**
 * One-off migration: dump the legacy annotations.realm into the JSON bundle
 * consumed by `elaws import-json`.
 *
 * This is NOT part of the Go server runtime. It exists only so existing
 * Catalystwo/iOS data can be moved once.
 *
 * Usage:
 *   cd realm-reader
 *   npm install
 *   node export-all.js ../storage/annotations.realm ../storage/annotations.json
 */
const fs = require('node:fs');
const path = require('node:path');
const Realm = require('realm');

const input = process.argv[2] || path.resolve(__dirname, '..', 'storage', 'annotations.realm');
const output = process.argv[3] || path.resolve(__dirname, '..', 'storage', 'annotations.json');

const SCHEMA = [
  {
    name: 'SelectionObject',
    primaryKey: 'uuid',
    properties: {
      uuid: 'string', lawNo: 'string', style: 'int',
      notes: { type: 'string', optional: true },
      row: 'int', startIndexInRow: 'int', startAnchor: 'string', startString: 'string',
      startStringOccurrenceIndex: 'int', endAnchor: 'string',
      endString: { type: 'string', optional: true },
      embeddedObjectTextRep: { type: 'string', optional: true },
      embeddedObject: { type: 'data', optional: true },
      attributedString: { type: 'data', optional: true },
      isDeleted: 'bool', createdAt: 'date', updatedAt: 'date',
    },
  },
  {
    name: 'Bookmark',
    primaryKey: 'uuid',
    properties: {
      uuid: 'string', filepath: 'string', order: 'int', title: 'string',
      lawNo: 'string', notes: { type: 'string', optional: true },
      anchor: 'string', row: 'int', isDeleted: 'bool',
      attributedString: { type: 'data', optional: true },
      createdAt: 'date', updatedAt: 'date',
    },
  },
  {
    name: 'DownloadedLaw',
    primaryKey: 'uuid',
    properties: {
      uuid: 'string', filepath: 'string', order: 'int', title: 'string',
      lawTitle: 'string', lawNum: 'string', lawEdition: 'string',
      mishikoLawNum: 'string', addedDate: { type: 'date', optional: true },
      filename: 'string', isDeleted: 'bool', createdAt: 'date', updatedAt: 'date',
    },
  },
  {
    name: 'Organizable',
    primaryKey: 'uuid',
    properties: {
      uuid: 'string', filepath: 'string', order: 'int', title: 'string',
      isDeleted: 'bool', createdAt: 'date', updatedAt: 'date',
    },
  },
  {
    name: 'Tag',
    primaryKey: 'uuid',
    properties: {
      lawNo: 'string', anchor: 'string', tagNumber: 'int',
      isDeleted: 'bool', uuid: 'string',
    },
  },
  {
    name: 'TagEntity',
    primaryKey: 'tagNumber',
    properties: {
      tagNumber: 'int', order: 'int', title: 'string', colorType: 'int', isDeleted: 'bool',
    },
  },
  {
    name: 'PendingSyncTask',
    primaryKey: 'id',
    properties: {
      id: 'string', recordName: 'string', objectType: 'string', deleteOperation: 'bool',
      zoneName: 'string', ownerName: 'string', objectPrimaryKey: 'string',
      dedupeKey: 'string', createdAt: 'date', updatedAt: 'date', retryCount: 'int',
      lastErrorCodeRaw: { type: 'int', optional: true },
      lastErrorDescription: { type: 'string', optional: true },
      nextAttemptAt: { type: 'date', optional: true },
      disabled: 'bool', note: { type: 'string', optional: true },
    },
  },
];

function iso(d) { return d instanceof Date ? d.toISOString() : null; }
function parentUuid(filepath) {
  const trimmed = String(filepath || '/').replace(/^\/+|\/+$/g, '');
  if (!trimmed) return null;
  const parts = trimmed.split('/');
  return parts[parts.length - 1] || null;
}
function absolutePath(row) {
  const base = String(row.filepath || '/');
  return `${base.endsWith('/') ? base : base + '/'}${row.uuid}/`;
}

async function main() {
  if (!fs.existsSync(input)) {
    throw new Error(`Realm file not found: ${input}`);
  }
  const realm = await Realm.open({
    path: input,
    schema: SCHEMA,
    schemaVersion: 23,
    readOnly: true,
  });

  const bundle = {
    version: 1,
    exportedAt: new Date().toISOString(),
    selections: [],
    bookmarks: [],
    tags: [],
    tagEntities: [],
    folders: [],
    downloads: [],
    tabs: [],
  };

  for (const s of realm.objects('SelectionObject')) {
    if (s.isDeleted) continue;
    bundle.selections.push({
      uuid: s.uuid, lawNo: s.lawNo, style: s.style,
      row: s.row, startIndexInRow: s.startIndexInRow,
      startAnchor: s.startAnchor, endAnchor: s.endAnchor,
      startString: s.startString, startStringOccurrenceIndex: s.startStringOccurrenceIndex,
      endString: s.endString ?? null, notes: s.notes ?? null,
      embeddedObjectTextRep: s.embeddedObjectTextRep ?? null,
      hasEmbeddedObject: Boolean(s.embeddedObject),
      hasAttributedString: Boolean(s.attributedString),
      isDeleted: false, createdAt: iso(s.createdAt), updatedAt: iso(s.updatedAt),
    });
  }

  for (const b of realm.objects('Bookmark')) {
    if (b.isDeleted) continue;
    bundle.bookmarks.push({
      uuid: b.uuid, lawNo: b.lawNo, filepath: b.filepath, anchor: b.anchor,
      row: b.row, title: b.title, notes: b.notes ?? null, order: b.order,
      isDeleted: false, createdAt: iso(b.createdAt), updatedAt: iso(b.updatedAt),
    });
  }

  for (const t of realm.objects('Tag')) {
    if (t.isDeleted) continue;
    bundle.tags.push({
      uuid: t.uuid, lawNo: t.lawNo, anchor: t.anchor,
      tagNumber: t.tagNumber, isDeleted: false,
    });
  }

  for (const t of realm.objects('TagEntity')) {
    if (t.isDeleted) continue;
    bundle.tagEntities.push({
      tagNumber: t.tagNumber, order: t.order, title: t.title,
      colorType: t.colorType, isDeleted: false,
    });
  }

  for (const f of realm.objects('Organizable')) {
    if (f.isDeleted) continue;
    bundle.folders.push({
      uuid: f.uuid, title: f.title, parentUuid: parentUuid(f.filepath),
      order: f.order, path: absolutePath(f), filepath: f.filepath,
      isDeleted: false, createdAt: iso(f.createdAt), updatedAt: iso(f.updatedAt),
    });
  }

  for (const d of realm.objects('DownloadedLaw')) {
    if (d.isDeleted) continue;
    bundle.downloads.push({
      uuid: d.uuid, lawNum: d.lawNum, lawTitle: d.lawTitle, lawEdition: d.lawEdition,
      lawNo: d.lawNum, filename: d.filename, filepath: d.filepath, order: d.order,
      title: d.title, addedDate: iso(d.addedDate), mishikoLawNum: d.mishikoLawNum,
      isDeleted: false, createdAt: iso(d.createdAt), updatedAt: iso(d.updatedAt),
    });
  }

  realm.close();
  fs.mkdirSync(path.dirname(output), { recursive: true });
  fs.writeFileSync(output, JSON.stringify(bundle, null, 2));
  console.log(`wrote ${output}`);
  console.log(
    `selections=${bundle.selections.length} bookmarks=${bundle.bookmarks.length} ` +
    `tags=${bundle.tags.length} tagEntities=${bundle.tagEntities.length} ` +
    `folders=${bundle.folders.length} downloads=${bundle.downloads.length}`,
  );
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
