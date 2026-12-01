#!/usr/bin/env node
// Usage: node convert-gameset.js <sku> [<sku>...] [--db=gameset_database.json] [--out=deck-original] [--split=100]
// Writes deck files with lines:  <sku>-<cardnumber> https://open.spotify.com/track/<id>
import fs from 'fs';
const args = process.argv.slice(2);
const opt = (n, d) => { const a = args.find(x => x.startsWith(`--${n}=`)); return a ? a.split('=')[1] : d; };
const skus = args.filter(a => !a.startsWith('--')).map(s => s.toLowerCase());
if (!skus.length) { console.error('Usage: node convert-gameset.js aaae0001 [more skus] [--split=100]'); process.exit(1); }
const dbFile = opt('db', 'gameset_database.json');
const outBase = opt('out', 'deck-original');
const split = parseInt(opt('split', '0'), 10) || 0;

let raw = fs.readFileSync(dbFile);
let txt = raw.toString('utf8').replace(/^﻿/, '');
const sets = JSON.parse(txt).gamesets;

const lines = [];
for (const sku of skus) {
  const set = sets.find(s => String(s.sku).toLowerCase() === sku);
  if (!set) { console.error(`Set not found: ${sku}`); continue; }
  const cards = (set.gameset_data && set.gameset_data.cards) || [];
  let n = 0;
  for (const c of cards) {
    if (!c.CardNumber || !c.Spotify) continue;
    lines.push(`${sku}-${String(c.CardNumber).trim().toLowerCase()} https://open.spotify.com/track/${String(c.Spotify).trim()}`);
    n++;
  }
  console.log(`${sku}: ${set.gameset_data.gameset_name} (${set.gameset_data.gameset_language}) - ${n} cards`);
}
lines.sort();
if (!lines.length) process.exit(1);
if (split > 0) {
  const files = [];
  for (let i = 0; i < lines.length; i += split) {
    const f = `${outBase}-${files.length + 1}.txt`;
    fs.writeFileSync(f, lines.slice(i, i + split).join('\n') + '\n', 'ascii');
    files.push(f);
  }
  console.log(`Wrote ${lines.length} lines to: ${files.join(', ')}`);
} else {
  fs.writeFileSync(`${outBase}.txt`, lines.join('\n') + '\n', 'ascii');
  console.log(`Wrote ${lines.length} lines to ${outBase}.txt`);
}
