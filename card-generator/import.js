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
//   --no-sheet                                import only: no QR codes / printable sheet
//                                             (use for original Hitster decks)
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

  // Line formats:
  //   <url>                      track or playlist
  //   <id> <url>                 fixed card id (used for original Hitster: sku-number)
  //   <id> <url> <year>          ... plus the year printed on the physical card
  const tracks = lines.map((line) => {
    const parts = line.split(/\s+/);
    if (parts.length === 1) return { url: parts[0] };
    const hasYear = parts.length >= 3 && /^\d{4}$/.test(parts[parts.length - 1]);
    const urlParts = hasYear ? parts.slice(1, -1) : parts.slice(1);
    const t = { id: parts[0], url: urlParts.join(' ') };
    if (hasYear) t.year = parseInt(parts[parts.length - 1], 10);
    return t;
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

if (flags['no-sheet'] === 'true') {
  console.log(`Import only (--no-sheet): ${cards.length} cards are on the server. No sheet generated.`);
  process.exit(0);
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

// Layout: every cell is absolutely positioned with fixed mm sizes. No grid,
// no flexbox, no gradients, no background images -> prints the same everywhere.
const PAGE_W = 194;   // A4 210mm - 2*8mm margin
const PAGE_H = 279;   // A4 297mm - 2*8mm margin - 2mm safety
const GAP = 2;
const CELL_W = (PAGE_W - (CELL_COLS - 1) * GAP) / CELL_COLS;
const CELL_H = (PAGE_H - (ROWS - 1) * GAP) / ROWS;
const u = (pct) => `${((pct / 100) * CELL_W).toFixed(2)}mm`;   // % of cell width
const mm = (n) => `${n.toFixed(2)}mm`;

let html = `<!doctype html>
<html lang="hu"><head><meta charset="utf-8">
<title>Dzsipster deck${filterLabel}</title>
<style>
  @page { size: A4; margin: 8mm; }
  * {
    box-sizing: border-box;
    -webkit-print-color-adjust: exact;
    print-color-adjust: exact;
  }
  html, body { margin: 0; padding: 0; }
  body { font-family: Arial, Helvetica, sans-serif; color: #1b1b1b; }

  .page {
    position: relative;
    width: ${PAGE_W}mm;
    height: ${PAGE_H}mm;
    page-break-after: always;
  }
  .page.last { page-break-after: auto; }

  .cell {
    position: absolute;
    width: ${mm(CELL_W)};
    height: ${mm(CELL_H)};
    border: 1px dashed #b0b0b0;
    overflow: hidden;
    background: #ffffff;
    text-align: center;
  }
  .mid { display: table; width: 100%; height: 100%; position: relative; z-index: 2; }
  .mid > div { display: table-cell; vertical-align: middle; text-align: center; }

  .brand {
    position: absolute; left: 0; right: 0; text-align: center; z-index: 3;
    font-size: ${u(4.2)}; font-weight: bold; letter-spacing: ${u(0.4)};
  }
  .brand.top { top: 2mm; }
  .brand.bottom { bottom: 1.8mm; }

  .qr-cell .brand { color: #1DB954; }
  .qr-cell img.qr { width: 80%; height: auto; display: block; margin: 0 auto; }
  .qr-cell .id {
    position: absolute; left: 0; right: 0; bottom: 1.8mm; text-align: center;
    font-family: "Courier New", monospace; font-size: ${u(5)}; color: #888;
  }

  .info-cell { background: #1b1b1b; color: #ffffff; }
  .info-cell img.cover {
    position: absolute; left: 0; top: 0; width: 100%; height: 100%;
    object-fit: cover; z-index: 0;
  }
  .info-cell .shade {
    position: absolute; left: 0; top: 0; right: 0; bottom: 0;
    background: rgba(0, 0, 0, 0.58); z-index: 1;
  }
  .info-cell .brand { color: #d8d8d8; }
  .info-cell .year   { font-size: ${u(30)}; font-weight: bold; line-height: 1.0; }
  .info-cell .artist { font-size: ${u(8.5)}; font-weight: bold; margin: 2.5mm 2mm 0; line-height: 1.15; word-wrap: break-word; }
  .info-cell .title  { font-size: ${u(6.8)}; font-style: italic; margin: 1.2mm 2mm 0; line-height: 1.2; word-wrap: break-word; color: #eeeeee; }
</style>
</head><body>
`;

pages.forEach((page, pi) => {
  html += `<div class="page${pi === pages.length - 1 ? ' last' : ''}">\n`;
  page.forEach((c, i) => {
    const row = Math.floor(i / PER_ROW);
    const pair = i % PER_ROW;
    const top = row * (CELL_H + GAP);
    const qrLeft = pair * 2 * (CELL_W + GAP);
    const infoLeft = (pair * 2 + 1) * (CELL_W + GAP);

    html += `<div class="cell qr-cell" style="left:${mm(qrLeft)};top:${mm(top)}">
  <div class="brand top">DZSIPSTER</div>
  <div class="mid"><div><img class="qr" src="qr/${c.id}.png" alt="${c.id}"></div></div>
  <div class="id">${c.id}</div>
</div>\n`;

    const hasCover = !!c.album_image_url;
    html += `<div class="cell info-cell" style="left:${mm(infoLeft)};top:${mm(top)}">
  ${hasCover ? `<img class="cover" src="covers/${c.id}.jpg" alt="">` : ''}
  <div class="shade"></div>
  <div class="mid"><div>
    <div class="year">${c.year}</div>
    <div class="artist">${safe(c.artist)}</div>
    <div class="title">${safe(c.title)}</div>
  </div></div>
  <div class="brand bottom">DZSIPSTER</div>
</div>\n`;
  });
  html += '</div>\n';
});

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
