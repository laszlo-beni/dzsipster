# Card generator

Fetches your deck from the server and produces a printable double-sided card sheet.

```bash
npm install

SERVER=http://localhost:8080 \
TOKEN=your-admin-token \
node generate.js
```

Outputs:

- `out/qr/<card_id>.png` — one QR PNG per card
- `out/cards.html` — A4 sheet, 3×3 grid, front (QR) and back (year/artist/title) on facing pages

Open `out/cards.html` in a browser and print double-sided (flip on long edge). Cut along the dashed lines. Done.
