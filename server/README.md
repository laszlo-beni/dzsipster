# Hitster Server

Tiny REST API that maps card IDs to Spotify tracks plus metadata (year / artist / title).

## Run with Docker

```bash
cp .env.example .env
# edit .env, set ADMIN_TOKEN to something secret

docker compose up -d --build
docker compose logs -f hitster-server
```

The DB lives in the named volume `hitster-data` and persists across rebuilds.

## Seed the deck

The seed script runs **inside the container** so it writes to the same SQLite file:

```bash
docker compose exec hitster-server node seed.js
```

That inserts 15 sample cards. Replace `seed.js` with your own deck — each card needs `id`, `spotify_uri`, `year`, `artist`, `title`.

## API

### Public

```bash
# Health
curl http://localhost:8080/health

# Look up a card (used by the Android app)
curl http://localhost:8080/cards/a7k2p9
# → {"id":"a7k2p9","spotify_uri":"spotify:track:...","year":1975,"artist":"Queen","title":"Bohemian Rhapsody"}
```

### Admin (Bearer token required)

```bash
TOKEN=$(grep ADMIN_TOKEN .env | cut -d= -f2)

# List all cards
curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/admin/cards

# Bulk insert / upsert
curl -X POST http://localhost:8080/admin/cards \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "cards": [
      {"id":"zzz999","spotify_uri":"spotify:track:1AhDOtG9vPSOmsWgNW0BEY","year":1971,"artist":"John Lennon","title":"Imagine"}
    ]
  }'

# Delete a card
curl -X DELETE -H "Authorization: Bearer $TOKEN" http://localhost:8080/admin/cards/zzz999
```

## Run without Docker

```bash
npm install
ADMIN_TOKEN=dev npm run seed
ADMIN_TOKEN=dev npm start
```

## Putting it on the public internet

The Android app needs HTTPS to talk to the server in production builds (cleartext is blocked by default on Android 9+). Easiest path:

- Run this behind a reverse proxy (Caddy, Traefik, nginx) that terminates TLS.
- Or use a tunnelling service (Cloudflare Tunnel, Tailscale Funnel, ngrok) for development.

For local testing on the same Wi-Fi, point the Android app at `http://192.168.x.x:8080/` and add a [network security config exception](https://developer.android.com/training/articles/security-config) — the Android README covers this.
