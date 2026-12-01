// Downloads the community Hitster mapping database and shows how a set
// (e.g. aaae0001) is stored, so we can convert it into a deck file.
//
// Usage:   node inspect-gameset.js aaae0001
// Needs internet access on the machine you run it on (the Pi is fine).

import fs from 'node:fs/promises';

const sku = (process.argv[2] || 'aaae0001').toLowerCase();
const URL = 'https://hitster.jumboplay.com/hitster-assets/gameset_database.json';

let text;
try {
  const r = await fetch(URL);
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  text = await r.text();
} catch (e) {
  console.error(`Download failed: ${e.message}`);
  console.error(`Download it in a browser instead, save it as gameset_database.json next to this file, and re-run.`);
  try { text = await fs.readFile('./gameset_database.json', 'utf8'); } catch { process.exit(1); }
}

const db = JSON.parse(text);
const short = (v) => JSON.stringify(v, null, 1).slice(0, 900);

console.log(`Top level: ${Array.isArray(db) ? `array (${db.length} items)` : `object, keys: ${Object.keys(db).slice(0, 15).join(', ')}`}`);

// find every place the sku string occurs (as key or value)
const hits = [];
(function walk(node, path) {
  if (hits.length >= 3 || node === null) return;
  if (typeof node === 'string') { if (node.toLowerCase() === sku) hits.push({ path, node }); return; }
  if (typeof node !== 'object') return;
  for (const [k, v] of Object.entries(node)) {
    if (k.toLowerCase() === sku) hits.push({ path: `${path}.${k}`, node: v });
    walk(v, `${path}.${k}`);
  }
})(db, '$');

if (!hits.length) {
  console.log(`\nNo occurrence of "${sku}" found. First part of the file:\n${text.slice(0, 1500)}`);
} else {
  for (const h of hits) console.log(`\n--- found at ${h.path} ---\n${short(h.node)}`);
}
