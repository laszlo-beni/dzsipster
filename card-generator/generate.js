// Generates QR codes + a printable HTML sheet from the deck on your server.
//
// Usage:
//   SERVER=http://localhost:8080 TOKEN=your-admin-token node generate.js
//
// Output:
//   ./out/qr/<card_id>.png   raw QR PNG per card
//   ./out/cards.html         printable A4 sheet, QR on front, year/title on back

import fs from 'node:fs/promises';
import path from 'node:path';
import QRCode from 'qrcode';

const SERVER = process.env.SERVER || 'http://localhost:8080';
const TOKEN = process.env.TOKEN || '';

if (!TOKEN) {
  console.error('Set TOKEN to your server ADMIN_TOKEN.');
  process.exit(1);
}

const OUT = path.resolve('./out');
const QR_DIR = path.join(OUT, 'qr');
await fs.mkdir(QR_DIR, { recursive: true });

console.log(`Fetching deck from ${SERVER}/admin/cards ...`);
const res = await fetch(`${SERVER}/admin/cards`, {
  headers: { Authorization: `Bearer ${TOKEN}` },
});
if (!res.ok) {
  console.error(`Server returned ${res.status}`);
  process.exit(1);
}
const { cards } = await res.json();
console.log(`Got ${cards.length} cards.`);

// 1. Generate a PNG QR for each card.
for (const c of cards) {
  const file = path.join(QR_DIR, `${c.id}.png`);
  await QRCode.toFile(file, c.id, {
    width: 600,
    margin: 1,
    errorCorrectionLevel: 'M',
  });
}
console.log(`Wrote ${cards.length} QR PNGs to ${QR_DIR}`);

// 2. Build a printable HTML sheet.
// 3 columns x 3 rows per A4 page, with the back side (year/artist/title) on the
// next page so you can print double-sided.
const PER_PAGE = 9;
const pages = [];
for (let i = 0; i < cards.length; i += PER_PAGE) {
  pages.push(cards.slice(i, i + PER_PAGE));
}

let html = `<!doctype html>
<html><head><meta charset="utf-8">
<title>Hitster deck</title>
<style>
  @page { size: A4; margin: 10mm; }
  body { font-family: -apple-system, system-ui, sans-serif; margin: 0; }
  .page { display: grid; grid-template-columns: repeat(3, 1fr); grid-template-rows: repeat(3, 1fr);
          width: 190mm; height: 277mm; gap: 4mm; page-break-after: always; }
  .card { border: 1px dashed #ccc; border-radius: 4mm; display: flex; flex-direction: column;
          align-items: center; justify-content: center; padding: 4mm; box-sizing: border-box; }
  .card img { width: 90%; height: auto; }
  .card .id { font-family: monospace; font-size: 10pt; color: #888; margin-top: 2mm; }
  .back .year { font-size: 36pt; font-weight: 700; }
  .back .artist { font-size: 14pt; margin-top: 2mm; text-align: center; }
  .back .title  { font-size: 12pt; color: #555; text-align: center; }
  /* Reverse columns on the back so duplex printing aligns properly */
  .page.back { direction: rtl; }
  .page.back .card { direction: ltr; }
</style>
</head><body>
`;

for (const page of pages) {
  // Front
  html += '<div class="page front">';
  for (const c of page) {
    html += `<div class="card">
      <img src="qr/${c.id}.png" alt="${c.id}">
      <div class="id">${c.id}</div>
    </div>`;
  }
  // Pad the rest of the grid with empty cells so the layout stays a 3x3.
  for (let i = page.length; i < PER_PAGE; i++) html += '<div class="card"></div>';
  html += '</div>';

  // Back
  html += '<div class="page back">';
  for (const c of page) {
    const safe = (s) => String(s).replace(/[<>&]/g, (ch) => ({ '<':'&lt;', '>':'&gt;', '&':'&amp;' }[ch]));
    html += `<div class="card back">
      <div class="year">${c.year}</div>
      <div class="artist">${safe(c.artist)}</div>
      <div class="title">${safe(c.title)}</div>
    </div>`;
  }
  for (let i = page.length; i < PER_PAGE; i++) html += '<div class="card"></div>';
  html += '</div>';
}

html += '</body></html>';

const htmlFile = path.join(OUT, 'cards.html');
await fs.writeFile(htmlFile, html);
console.log(`Wrote printable sheet to ${htmlFile}`);
console.log('Open it in a browser and print double-sided (flip on long edge).');
