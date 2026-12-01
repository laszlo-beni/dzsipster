// Imports deck.txt URLs to the server, generates QR PNGs, downloads album covers,
// produces printable HTML. Supports both individual track URLs AND playlist URLs
// (server-side expansion).
//
// Usage:
//   TOKEN=... node import.js deck.txt
//   TOKEN=... node import.js deck.txt --decade=80s --out=out-80s
//   TOKEN=... node import.js deck.txt --shuffle --limit=30
//   TOKEN=... node import.js deck.txt --per-row=2 --rows=6     (12 cards / page)
//   TOKEN=... node import.js --from-db --decade=80s --rows=6   (no Spotify calls)
//
// Flags:
//   --decade=70s|80s|90s|2000s|2010s|2020s    convenience filter
//   --year-min=NNNN, --year-max=NNNN          custom range
//   --out=DIR                                 output directory (default: ./out)
//   --shuffle                                 randomize card order
//   --limit=N                                 cap total cards to N (after filter)
//   --per-row=N                               cards per row (default 2)
//   --rows=N                                  rows per page (default 5)
//   --from-db                                 reprint cards already on the server;
//                                             no deck file, no Spotify calls
//
// One card = a QR cell + an info cell side by side, so --per-row=2 gives
// 4 cells across the A4 page. Text scales with the cell size automatically.

import fs from 'node:fs/promises';
import path from 'node:path';
import QRCode from 'qrcode';

const SERVER = process.env.SERVER || 'http://localhost:8086';
const TOKEN = process.env.TOKEN;
const positionals = [];
const flags = {};
for (const arg of process.argv.slice(2)) {
  if (arg.startsWith('--')) {
    const [k, v = 'true'] = arg.slice(2).split('=');
    flags[k] = v;
  } else {
    positionals.push(arg);
  }
}
const inputFile = positionals[0];

if (!TOKEN) {
  console.error('Set TOKEN env var (your server ADMIN_TOKEN).');
  process.exit(1);
}
const FROM_DB = flags['from-db'] === 'true';
if (!inputFile && !FROM_DB) {
  console.error('Usage: TOKEN=... node import.js <deck.txt> [--decade=80s] [--year-min=N --year-max=N] [--out=DIR] [--shuffle] [--limit=N] [--per-row=N] [--rows=N]\n   or: TOKEN=... node import.js --from-db [flags]');
  process.exit(1);
}

const DECADE_RANGES = {
  '60s':   [1960, 1969],
  '70s':   [1970, 1979],
  '80s':   [1980, 1989],
  '90s':   [1990, 1999],
  '2000s': [2000, 2009],
  '2010s': [2010, 2019],
  '2020s': [2020, 2029],
};

let yearMin = 0;
let yearMax = 9999;
if (flags.decade) {
  const r = DECADE_RANGES[flags.decade];
  if (!r) {
    console.error(`Unknown --decade: ${flags.decade}. Try: ${Object.keys(DECADE_RANGES).join(', ')}`);
    process.exit(1);
  }
  [yearMin, yearMax] = r;
}
if (flags['year-min']) yearMin = parseInt(flags['year-min'], 10);
if (flags['year-max']) yearMax = parseInt(flags['year-max'], 10);

// ----- Print grid -----
const PER_ROW = Math.min(Math.max(parseInt(flags['per-row'] || '2', 10) || 2, 1), 4);
const ROWS = Math.min(Math.max(parseInt(flags.rows || '5', 10) || 5, 1), 10);
const CARDS_PER_PAGE = PER_ROW * ROWS;
const CELL_COLS = PER_ROW * 2; // each card = QR cell + info cell

const OUT = path.resolve(flags.out || './out');
const QR_DIR = path.join(OUT, 'qr');
const COVERS_DIR = path.join(OUT, 'covers');
const HTML_FILE = path.join(OUT, 'cards.html');

console.log(`[0/4] Preparing ${OUT} (QR and cover files already there are reused) ...`);
await fs.mkdir(QR_DIR, { recursive: true });
await fs.mkdir(COVERS_DIR, { recursive: true });
await fs.rm(HTML_FILE, { force: true });
const exists = (p) => fs.access(p).then(() => true, () => false);

let cards;

if (FROM_DB) {
  console.log(`[1/4] Reading cards already on ${SERVER} (no Spotify calls) ...`);
  const rdb = await fetch(`${SERVER}/admin/cards`, { headers: { Authorization: `Bearer ${TOKEN}` } });
  const jdb = await rdb.json();
  if (!rdb.ok) {
    console.error('Server error:', jdb);
    process.exit(1);
  }
  cards = jdb.cards;
  console.log(`      ✓ ${cards.length} cards in the database.`);
} else {
  // ----- Parse deck.txt (tolerates UTF-8 BOM and UTF-16 files from PowerShell) -----
  const raw = await fs.readFile(inputFile);
  let content;
  if (raw[0] === 0xff && raw[1] === 0xfe) content = raw.toString('utf16le');
  else if (raw.includes(0)) content = raw.toString('utf16le');
  else content = raw.toString('utf-8');
  content = content.replace(/^\uFEFF/, '');

  const lines = content.split(/\r?\n/).map((l) => l.trim()).filter((l) => l && !l.startsWith('#'));

  if (lines.length === 0) {
    console.error(`${inputFile} has no usable lines.`);
    process.exit(1);
  }

  const tracks = lines.map((line) => {
    const parts = line.split(/\s+/);
    if (parts.length === 1) return { url: parts[0] };
    return { id: parts[0], url: parts.slice(1).join(' ') };
  });

  const inputPlaylists = tracks.filter(t =>
    /playlist/.test(t.url) || /spotify:playlist:/.test(t.url)
  ).length;
  const inputSingleTracks = tracks.length - inputPlaylists;
  console.log(`[1/4] Importing via ${SERVER} ...`);
  console.log(`      → ${inputSingleTracks} track URL${inputSingleTracks === 1 ? '' : 's'} + ${inputPlaylists} playlist URL${inputPlaylists === 1 ? '' : 's'}`);

  const r = await fetch(`${SERVER}/admin/cards/enrich`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${TOKEN}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ tracks }),
  });
  const json = await r.json();
  if (!r.ok) {
    console.error('Server error:', json);
    process.exit(1);
  }
  cards = json.inserted;
  const playlistsExpanded = json.playlists_expanded || [];

  if (playlistsExpanded.length > 0) {
    console.log(`      Playlists expanded:`);
    for (const p of playlistsExpanded) {
      console.log(`        ${p.playlist_id}: ${p.track_count} tracks`);
    }
  }
  console.log(`      ✓ ${cards.length} cards inserted.`);

}

if (yearMin > 0 || yearMax < 9999) {
  const before = cards.length;
  cards = cards.filter((c) => c.year >= yearMin && c.year <= yearMax);
  console.log(`      → filtered to ${cards.length}/${before} in ${yearMin}-${yearMax}`);
}

if (flags.shuffle) {
  for (let i = cards.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [cards[i], cards[j]] = [cards[j], cards[i]];
  }
  console.log(`      → shuffled card order`);
}

if (flags.limit) {
  const limit = parseInt(flags.limit, 10);
  if (Number.isFinite(limit) && limit > 0 && cards.length > limit) {
    cards = cards.slice(0, limit);
    console.log(`      → limited to first ${limit} cards`);
  }
}

if (cards.length === 0) {
  console.error('No cards survived processing. Nothing to print.');
  process.exit(0);
}

// ----- Generate QR codes -----
console.log(`[2/4] Generating ${cards.length} QR codes ...`);
for (const c of cards) {
  if (await exists(path.join(QR_DIR, `${c.id}.png`))) continue;
  await QRCode.toFile(path.join(QR_DIR, `${c.id}.png`), c.id, {
    width: 700,
    margin: 1,
    errorCorrectionLevel: 'M',
  });
}

// ----- Download album covers (parallel, batched) -----
console.log(`[3/4] Downloading album covers (parallel) ...`);
const CONCURRENCY = 8;
let coversOk = 0;
let coversFailed = 0;

async function downloadCover(card) {
  if (await exists(path.join(COVERS_DIR, `${card.id}.jpg`))) return true;
  if (!card.album_image_url) return false;
  try {
    const resp = await fetch(card.album_image_url);
    if (!resp.ok) throw new Error(`HTTP ${resp.status}`);
    const buf = Buffer.from(await resp.arrayBuffer());
    await fs.writeFile(path.join(COVERS_DIR, `${card.id}.jpg`), buf);
    return true;
  } catch (e) {
    console.warn(`      ! cover failed for ${card.id} (${card.artist} — ${card.title}): ${e.message}`);
    return false;
  }
}

for (let i = 0; i < cards.length; i += CONCURRENCY) {
  const chunk = cards.slice(i, i + CONCURRENCY);
  const results = await Promise.all(chunk.map(downloadCover));
  for (const ok of results) {
    if (ok) coversOk++;
    else coversFailed++;
  }
  process.stdout.write(`      → ${coversOk + coversFailed}/${cards.length}\r`);
}
process.stdout.write('\n');
console.log(`      ✓ ${coversOk} covers saved, ${coversFailed} missing.`);

// ----- Build printable HTML -----
console.log(`[4/4] Building printable sheet (${PER_ROW} cards/row × ${ROWS} rows = ${CARDS_PER_PAGE}/page) ...`);

const pages = [];
for (let i = 0; i < cards.length; i += CARDS_PER_PAGE) {
  pages.push(cards.slice(i, i + CARDS_PER_PAGE));
}

const safe = (s) =>
  String(s).replace(/[<>&"]/g, (ch) => ({
    '<': '&lt;', '>': '&gt;', '&': '&amp;', '"': '&quot;',
  }[ch]));

const filterLabel = (() => {
  const bits = [];
  if (flags.decade) bits.push(flags.decade);
  if (yearMin > 0 && yearMax < 9999 && !flags.decade) bits.push(`${yearMin}-${yearMax}`);
  if (flags.shuffle) bits.push('shuffled');
  if (flags.limit) bits.push(`limit ${flags.limit}`);
  return bits.length ? ` — ${bits.join(', ')}` : '';
})();

// Text sizes are plain mm values computed from the cell width, so they scale
// with the grid without any fancy CSS (container units break in print).
const CELL_W = (194 - (CELL_COLS - 1) * 2) / CELL_COLS;
const u = (pct) => `${((pct / 100) * CELL_W).toFixed(2)}mm`;

let html = `<!doctype html>
<html lang="hu"><head><meta charset="utf-8">
<title>Dzsipster deck${filterLabel}</title>
<style>
  @page { size: A4; margin: 8mm; }
  * { box-sizing: border-box; }
  body {
    font-family: -apple-system, system-ui, "Segoe UI", Roboto, sans-serif;
    margin: 0;
    color: #1b1b1b;
    -webkit-print-color-adjust: exact;
    print-color-adjust: exact;
  }

  .page {
    display: grid;
    grid-template-columns: repeat(${CELL_COLS}, 1fr);
    grid-template-rows: repeat(${ROWS}, 1fr);
    width: 194mm;
    height: 279mm;
    gap: 2mm;
    page-break-after: always;
  }
  .page:last-child { page-break-after: auto; }

  .cell {
    border: 1px dashed #c4c4c4;
    border-radius: 2.5mm;
    position: relative;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    overflow: hidden;
    background: #ffffff;
  }

  .brand {
    font-size: ${u(4.2)};
    font-weight: 700;
    letter-spacing: ${u(0.4)};
    text-transform: uppercase;
  }

  .qr-cell { padding: 2.5mm; }
  .qr-cell .brand { color: #1DB954; position: absolute; top: 2mm; left: 50%; transform: translateX(-50%); }
  .qr-cell img { width: 82%; height: auto; image-rendering: pixelated; margin-top: 2mm; }
  .qr-cell .id {
    position: absolute; bottom: 1.8mm;
    font-family: "SF Mono", "Courier New", monospace;
    font-size: ${u(5)}; color: #999; letter-spacing: ${u(0.3)};
  }

  .info-cell {
    background-size: cover;
    background-position: center;
    background-color: #1b1b1b;
    color: white;
    padding: 0;
  }
  .info-cell::before {
    content: '';
    position: absolute;
    inset: 0;
    background: linear-gradient(160deg,
      rgba(0,0,0,0.30) 0%,
      rgba(0,0,0,0.55) 45%,
      rgba(0,0,0,0.85) 100%);
    z-index: 0;
  }
  .info-cell .info-content {
    position: relative;
    z-index: 1;
    padding: 4mm 2.5mm 5mm;
    width: 100%;
    height: 100%;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    text-align: center;
    text-shadow: 0 1px 3px rgba(0, 0, 0, 0.85);
  }
  .info-cell .year   { font-size: ${u(30)}; font-weight: 900; line-height: 1; letter-spacing: -${u(0.8)}; }
  .info-cell .artist { font-size: ${u(8.5)}; font-weight: 700; margin-top: 2.5mm; line-height: 1.12; max-width: 100%; overflow-wrap: anywhere; }
  .info-cell .title  { font-size: ${u(6.8)}; font-style: italic; margin-top: 1.2mm; line-height: 1.2; max-width: 100%; overflow-wrap: anywhere; color: rgba(255,255,255,0.92); }
  .info-cell .brand  { color: rgba(255,255,255,0.7); position: absolute; bottom: 1.8mm; left: 50%; transform: translateX(-50%); z-index: 2; }

  .empty { border: 1px dashed transparent; }
</style>
</head><body>
`;

for (const page of pages) {
  html += '<div class="page">';
  for (const c of page) {
    html += `<div class="cell qr-cell">
      <div class="brand">DZSIPSTER</div>
      <img src="qr/${c.id}.png" alt="${c.id}">
      <div class="id">${c.id}</div>
    </div>`;
    const coverPath = c.album_image_url ? `covers/${c.id}.jpg` : '';
    const bgStyle = coverPath ? ` style="background-image: url('${coverPath}')"` : '';
    html += `<div class="cell info-cell"${bgStyle}>
      <div class="info-content">
        <div class="year">${c.year}</div>
        <div class="artist">${safe(c.artist)}</div>
        <div class="title">${safe(c.title)}</div>
      </div>
      <div class="brand">DZSIPSTER</div>
    </div>`;
  }
  const usedCells = page.length * 2;
  const totalCells = CARDS_PER_PAGE * 2;
  for (let i = usedCells; i < totalCells; i++) {
    html += '<div class="cell empty"></div>';
  }
  html += '</div>';
}

html += '</body></html>';

await fs.writeFile(HTML_FILE, html);
console.log(`      ✓ Wrote ${HTML_FILE}`);

console.log(`\nDone. ${cards.length} cards across ${pages.length} page${pages.length === 1 ? '' : 's'}${filterLabel}:`);
const showLimit = 30;
for (const c of cards.slice(0, showLimit)) {
  console.log(`  ${c.id}  ${c.year}  ${c.artist} — ${c.title}`);
}
if (cards.length > showLimit) {
  console.log(`  ... and ${cards.length - showLimit} more`);
}
console.log(`\nOpen ${HTML_FILE} to print (Chrome/Edge: Margins = Default, Scale = 100%, Background graphics ON).`);
