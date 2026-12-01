import express from 'express';
import crypto from 'node:crypto';
import { db, initDb, getSetting, setSetting, deleteSetting } from './db.js';

initDb();

const app = express();
app.use(express.json({ limit: '1mb' }));
app.use((req, _res, next) => {
  console.log(`${new Date().toISOString()} ${req.method} ${req.path}`);
  next();
});

const ADMIN_TOKEN = process.env.ADMIN_TOKEN || '';
const SPOTIFY_CLIENT_ID = process.env.SPOTIFY_CLIENT_ID || '';
const SPOTIFY_CLIENT_SECRET = process.env.SPOTIFY_CLIENT_SECRET || '';
const SPOTIFY_REDIRECT_URI =
  process.env.SPOTIFY_REDIRECT_URI || 'http://127.0.0.1:8086/admin/spotify/callback';

if (!ADMIN_TOKEN) {
  console.warn('WARNING: ADMIN_TOKEN is not set — admin endpoints will reject all requests.');
}
if (!SPOTIFY_CLIENT_ID || !SPOTIFY_CLIENT_SECRET) {
  console.warn('WARNING: SPOTIFY_CLIENT_ID / SPOTIFY_CLIENT_SECRET not set.');
}

// ========== Auth middleware ==========
// Accepts admin token in either Authorization: Bearer header or ?token= query param.
// The query-param variant exists so browsers can hit `/admin/spotify/login?token=...`.

function checkAdminToken(req) {
  const header = req.headers.authorization || '';
  const headerToken = header.startsWith('Bearer ') ? header.slice(7) : '';
  const queryToken = req.query.token || '';
  return ADMIN_TOKEN && (headerToken === ADMIN_TOKEN || queryToken === ADMIN_TOKEN);
}

function requireAdmin(req, res, next) {
  if (!checkAdminToken(req)) {
    return res.status(401).json({ error: 'unauthorized' });
  }
  next();
}

// ========== Spotify auth (client credentials + user OAuth) ==========

// Client credentials cache (fallback)
let ccToken = null;
let ccExpiry = 0;

async function getClientCredentialsToken() {
  if (ccToken && Date.now() < ccExpiry) return ccToken;
  if (!SPOTIFY_CLIENT_ID || !SPOTIFY_CLIENT_SECRET) {
    throw new Error('SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET must be set in env');
  }
  const auth = Buffer.from(`${SPOTIFY_CLIENT_ID}:${SPOTIFY_CLIENT_SECRET}`).toString('base64');
  const r = await fetch('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: { Authorization: `Basic ${auth}`, 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=client_credentials',
  });
  if (!r.ok) throw new Error(`Spotify auth (cc) failed: ${r.status} ${await r.text()}`);
  const json = await r.json();
  ccToken = json.access_token;
  ccExpiry = Date.now() + (json.expires_in - 60) * 1000;
  return ccToken;
}

// User OAuth token cache
let userToken = null;
let userTokenExpiry = 0;

async function refreshUserToken() {
  const refreshToken = getSetting('spotify_refresh_token');
  if (!refreshToken) return null;
  const auth = Buffer.from(`${SPOTIFY_CLIENT_ID}:${SPOTIFY_CLIENT_SECRET}`).toString('base64');
  const r = await fetch('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: { Authorization: `Basic ${auth}`, 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'refresh_token',
      refresh_token: refreshToken,
    }).toString(),
  });
  if (!r.ok) {
    const text = await r.text();
    console.error(`[spotify] refresh failed: ${r.status} ${text}`);
    if (r.status === 400 || r.status === 401) {
      // Token revoked or invalid — clear it
      console.warn('[spotify] clearing refresh token (revoked or invalid)');
      deleteSetting('spotify_refresh_token');
    }
    return null;
  }
  const json = await r.json();
  userToken = json.access_token;
  userTokenExpiry = Date.now() + (json.expires_in - 60) * 1000;
  // Spotify sometimes rotates the refresh token
  if (json.refresh_token) setSetting('spotify_refresh_token', json.refresh_token);
  return userToken;
}

/**
 * Returns the best available Spotify access token:
 *   1. cached user token (if not expired)
 *   2. fresh user token via refresh (if refresh token exists)
 *   3. client credentials fallback
 */
async function getSpotifyToken() {
  // Try user token first
  if (userToken && Date.now() < userTokenExpiry) return { token: userToken, mode: 'user' };
  if (getSetting('spotify_refresh_token')) {
    const t = await refreshUserToken();
    if (t) return { token: t, mode: 'user' };
  }
  // Fallback to client credentials
  const t = await getClientCredentialsToken();
  return { token: t, mode: 'cc' };
}

// ========== Spotify URL helpers ==========

function extractSpotifyTrackId(s) {
  if (!s) return null;
  let m = s.match(/spotify:track:([a-zA-Z0-9]+)/);
  if (m) return m[1];
  m = s.match(/open\.spotify\.com\/(?:intl-\w+\/)?track\/([a-zA-Z0-9]+)/);
  if (m) return m[1];
  if (/^[a-zA-Z0-9]{22}$/.test(s.trim())) return s.trim();
  return null;
}

function extractSpotifyPlaylistId(s) {
  if (!s) return null;
  let m = s.match(/spotify:playlist:([a-zA-Z0-9]+)/);
  if (m) return m[1];
  m = s.match(/open\.spotify\.com\/(?:intl-\w+\/)?playlist\/([a-zA-Z0-9]+)/);
  if (m) return m[1];
  return null;
}

function generateCardId() {
  return crypto.randomBytes(4).toString('hex').slice(0, 6);
}

function pickAlbumImage(images) {
  if (!Array.isArray(images) || images.length === 0) return null;
  const sorted = [...images].sort((a, b) => (b.width || 0) - (a.width || 0));
  return sorted[Math.min(1, sorted.length - 1)].url;
}

function rateLimitError(r) {
  const wait = parseInt(r.headers.get('retry-after') || '0', 10);
  const mins = wait ? Math.ceil(wait / 60) : null;
  const e = new Error(
    `Spotify rate limit (429). ` +
    (wait ? `Spotify says wait ${wait}s (~${mins} min) before retrying. ` : '') +
    `Already-imported tracks are cached and won't hit Spotify again; ` +
    `use "node import.js --from-db" to reprint without any Spotify calls.`
  );
  e.status = 429;
  e.retryAfter = wait || null;
  return e;
}

async function fetchSpotifyTrack(trackId) {
  const { token } = await getSpotifyToken();
  const r = await fetch(`https://api.spotify.com/v1/tracks/${trackId}`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (r.status === 429) throw rateLimitError(r);
  if (!r.ok) throw new Error(`Spotify API ${r.status} for track ${trackId}`);
  return r.json();
}

/**
 * Fetches a Spotify playlist's tracks with pagination. Throws useful errors
 * when 403/404 happen (most common issue right now is the API restrictions).
 */
async function fetchPlaylistTracks(playlistId) {
  const { token, mode } = await getSpotifyToken();
  const tracks = [];
  const MAX_TRACKS = 1000;
  const fields = 'next,items(track(id,uri,name,artists(name),album(release_date,images),type,is_local))';
  let url = `https://api.spotify.com/v1/playlists/${playlistId}/tracks?limit=100&fields=${encodeURIComponent(fields)}`;

  console.log(`[spotify] fetching playlist ${playlistId} via ${mode === 'user' ? 'user OAuth' : 'client credentials'}`);

  while (url) {
    const r = await fetch(url, { headers: { Authorization: `Bearer ${token}` } });
    if (r.status === 429) throw rateLimitError(r);
    if (!r.ok) {
      const body = await r.text();
      // Better error messages for common failure modes
      if (r.status === 403) {
        if (playlistId.startsWith('37i9dQZF1')) {
          throw new Error(
            `Spotify blocks editorial playlists (37i9dQZF1...) for new apps. ` +
            `Use a user-created public playlist, or set up user OAuth via /admin/spotify/login.`
          );
        }
        if (mode === 'cc') {
          throw new Error(
            `Spotify API 403 for playlist ${playlistId}. The client-credentials flow can no longer ` +
            `read most user playlists. Set up user OAuth by visiting: ` +
            `${SPOTIFY_REDIRECT_URI.replace('/callback', '/login')}?token=YOUR_ADMIN_TOKEN`
          );
        }
        throw new Error(
          `Spotify API 403 for playlist ${playlistId} even with user OAuth. ` +
          `Either the playlist isn't accessible by your Spotify account, or your OAuth token was revoked. ` +
          `Try /admin/spotify/logout then /admin/spotify/login to re-authorize.`
        );
      }
      if (r.status === 404) {
        throw new Error(
          `Spotify API 404 for playlist ${playlistId} — playlist doesn't exist or isn't visible to your account.`
        );
      }
      throw new Error(`Spotify API ${r.status} for playlist ${playlistId}: ${body.slice(0, 200)}`);
    }
    const data = await r.json();
    for (const item of data.items || []) {
      const t = item.track;
      if (!t || t.is_local) continue;
      if (t.type && t.type !== 'track') continue;
      if (!t.uri || !t.uri.startsWith('spotify:track:')) continue;
      if (!t.id) continue;
      tracks.push(t);
      if (tracks.length >= MAX_TRACKS) {
        console.warn(`[spotify] playlist ${playlistId} truncated at ${MAX_TRACKS}`);
        return tracks;
      }
    }
    url = data.next;
  }
  return tracks;
}

// ========== OAuth endpoints ==========

// Short-lived state map for CSRF protection
const oauthStates = new Map();
setInterval(() => {
  const now = Date.now();
  for (const [k, v] of oauthStates) {
    if (now - v > 10 * 60 * 1000) oauthStates.delete(k);
  }
}, 60 * 1000).unref?.();

app.get('/admin/spotify/login', requireAdmin, (_req, res) => {
  if (!SPOTIFY_CLIENT_ID) {
    return res.status(500).send('SPOTIFY_CLIENT_ID is not configured');
  }
  const state = crypto.randomBytes(16).toString('hex');
  oauthStates.set(state, Date.now());

  const scopes = ['playlist-read-private', 'playlist-read-collaborative', 'user-library-read'];
  const params = new URLSearchParams({
    client_id: SPOTIFY_CLIENT_ID,
    response_type: 'code',
    redirect_uri: SPOTIFY_REDIRECT_URI,
    scope: scopes.join(' '),
    state,
    show_dialog: 'true',
  });
  res.redirect(`https://accounts.spotify.com/authorize?${params}`);
});

app.get('/admin/spotify/callback', async (req, res) => {
  const { code, state, error } = req.query;

  if (error) {
    return res.status(400).send(errorPage(`Spotify auth declined: ${error}`));
  }
  if (!code || !state || !oauthStates.has(state)) {
    return res.status(400).send(errorPage('Invalid or expired OAuth state. Restart the flow from /admin/spotify/login.'));
  }
  oauthStates.delete(state);

  try {
    const auth = Buffer.from(`${SPOTIFY_CLIENT_ID}:${SPOTIFY_CLIENT_SECRET}`).toString('base64');
    const r = await fetch('https://accounts.spotify.com/api/token', {
      method: 'POST',
      headers: { Authorization: `Basic ${auth}`, 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'authorization_code',
        code: String(code),
        redirect_uri: SPOTIFY_REDIRECT_URI,
      }).toString(),
    });
    if (!r.ok) {
      const text = await r.text();
      return res.status(500).send(errorPage(`Token exchange failed: ${r.status}\n\n${text}`));
    }
    const json = await r.json();
    if (!json.refresh_token) {
      return res.status(500).send(errorPage('No refresh_token in Spotify response'));
    }

    setSetting('spotify_refresh_token', json.refresh_token);
    userToken = json.access_token;
    userTokenExpiry = Date.now() + (json.expires_in - 60) * 1000;

    res.send(successPage());
  } catch (e) {
    console.error('[oauth] callback error', e);
    res.status(500).send(errorPage(e.message));
  }
});

app.get('/admin/spotify/status', requireAdmin, (_req, res) => {
  res.json({
    user_oauth: !!getSetting('spotify_refresh_token'),
    redirect_uri: SPOTIFY_REDIRECT_URI,
    client_id_set: !!SPOTIFY_CLIENT_ID,
    client_secret_set: !!SPOTIFY_CLIENT_SECRET,
  });
});

app.post('/admin/spotify/logout', requireAdmin, (_req, res) => {
  deleteSetting('spotify_refresh_token');
  userToken = null;
  userTokenExpiry = 0;
  res.json({ ok: true });
});

function successPage() {
  return `<!doctype html>
<html lang="hu"><head><meta charset="utf-8"><title>Spotify connected — Dzsipster</title>
<style>
body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", system-ui, sans-serif;
       max-width: 520px; margin: 60px auto; padding: 24px; text-align: center;
       background: #121212; color: #fff; }
.check { font-size: 96px; color: #1DB954; line-height: 1; margin-bottom: 8px; }
h1 { color: #1DB954; margin: 0 0 16px; }
code { background: #2a2a2a; padding: 3px 8px; border-radius: 4px; font-size: 13px; color: #1DB954; }
p { line-height: 1.6; color: #ccc; }
</style></head><body>
<div class="check">✓</div>
<h1>Spotify connected</h1>
<p>Your Dzsipster server can now read your playlists, including private ones.</p>
<p>You can close this tab and run <code>node import.js deck.txt</code> again.</p>
</body></html>`;
}

function errorPage(msg) {
  const safe = String(msg).replace(/</g, '&lt;');
  return `<!doctype html>
<html lang="hu"><head><meta charset="utf-8"><title>Spotify error — Dzsipster</title>
<style>
body { font-family: -apple-system, system-ui, sans-serif; max-width: 600px; margin: 60px auto; padding: 24px;
       background: #121212; color: #fff; }
h1 { color: #E53935; }
pre { background: #2a2a2a; padding: 12px; border-radius: 6px; overflow-x: auto; color: #f88; white-space: pre-wrap; }
</style></head><body>
<h1>✗ Auth failed</h1>
<pre>${safe}</pre>
</body></html>`;
}

// ========== Cards ==========

function validCard(c) {
  return c
    && typeof c.id === 'string' && c.id.length > 0
    && typeof c.spotify_uri === 'string' && c.spotify_uri.startsWith('spotify:')
    && Number.isInteger(c.year) && c.year > 1800 && c.year < 2100
    && typeof c.artist === 'string' && c.artist.length > 0
    && typeof c.title === 'string' && c.title.length > 0;
}

app.get('/health', (_req, res) => {
  res.json({
    ok: true,
    time: new Date().toISOString(),
    spotify_user_oauth: !!getSetting('spotify_refresh_token'),
  });
});

app.get('/cards/:id', (req, res) => {
  const id = String(req.params.id).trim();
  const row = db.prepare(
    'SELECT id, spotify_uri, year, artist, title, album_image_url FROM cards WHERE id = ?'
  ).get(id);
  if (!row) return res.status(404).json({ error: 'unknown card' });
  res.json(row);
});

app.get('/admin/cards', requireAdmin, (_req, res) => {
  const rows = db.prepare(
    'SELECT id, spotify_uri, year, artist, title, album_image_url FROM cards ORDER BY year, artist'
  ).all();
  res.json({ count: rows.length, cards: rows });
});

app.post('/admin/cards', requireAdmin, (req, res) => {
  const cards = req.body && req.body.cards;
  if (!Array.isArray(cards) || cards.length === 0) {
    return res.status(400).json({ error: 'body.cards must be a non-empty array' });
  }
  for (const c of cards) {
    if (!validCard(c)) return res.status(400).json({ error: 'invalid card', card: c });
  }
  const stmt = db.prepare(
    'INSERT OR REPLACE INTO cards (id, spotify_uri, year, artist, title, album_image_url) VALUES (?, ?, ?, ?, ?, ?)'
  );
  const tx = db.transaction((cs) => {
    for (const c of cs) {
      stmt.run(c.id, c.spotify_uri, c.year, c.artist, c.title, c.album_image_url || null);
    }
  });
  tx(cards);
  res.json({ inserted: cards.length });
});

app.delete('/admin/cards/:id', requireAdmin, (req, res) => {
  const r = db.prepare('DELETE FROM cards WHERE id = ?').run(req.params.id);
  res.json({ deleted: r.changes });
});

app.post('/admin/cards/enrich', requireAdmin, async (req, res) => {
  const tracks = req.body && req.body.tracks;
  if (!Array.isArray(tracks) || tracks.length === 0) {
    return res.status(400).json({ error: 'body.tracks must be a non-empty array of {url, id?}' });
  }

  try {
    const collected = [];
    const playlistsExpanded = [];

    for (const t of tracks) {
      const playlistId = extractSpotifyPlaylistId(t.url);
      if (playlistId) {
        console.log(`[enrich] Expanding playlist ${playlistId} ...`);
        const ptracks = await fetchPlaylistTracks(playlistId);
        console.log(`[enrich]   → ${ptracks.length} tracks`);
        playlistsExpanded.push({ url: t.url, playlist_id: playlistId, track_count: ptracks.length });
        for (const pt of ptracks) collected.push({ data: pt, providedId: null });
        continue;
      }
      const trackId = extractSpotifyTrackId(t.url);
      if (!trackId) {
        return res.status(400).json({ error: `Could not extract Spotify track or playlist ID from: ${t.url}` });
      }
      // Cache: a card already in the DB never needs Spotify again.
      //  - explicit id (original Hitster): match on that id, uri and year
      //  - no id: match any card for the same track
      const cached = t.id
        ? db.prepare(
            'SELECT id, spotify_uri, year, artist, title, album_image_url FROM cards WHERE id = ? AND spotify_uri = ?'
          ).get(t.id, `spotify:track:${trackId}`)
        : db.prepare(
            'SELECT id, spotify_uri, year, artist, title, album_image_url FROM cards WHERE spotify_uri = ?'
          ).get(`spotify:track:${trackId}`);
      const yearOk = !t.year || t.year === cached?.year;
      if (cached && yearOk) {
        collected.push({ cached });
        continue;
      }
      const data = await fetchSpotifyTrack(trackId);
      collected.push({ data, providedId: t.id || null, yearOverride: Number.isInteger(t.year) ? t.year : null });
    }

    const cards = [];
    const seenUris = new Set();
    const existsByUri = db.prepare('SELECT id FROM cards WHERE spotify_uri = ?');

    let cachedCount = 0;
    for (const { data, providedId, cached, yearOverride } of collected) {
      if (cached) {
        if (seenUris.has(cached.id)) continue;
        seenUris.add(cached.id);
        cards.push(cached);
        cachedCount++;
        continue;
      }
      const spotifyUri = data.uri;
      if (!spotifyUri || !spotifyUri.startsWith('spotify:track:')) continue;
      // Dedupe by card id when one was given (several cards may share a song),
      // otherwise by track.
      const dedupeKey = providedId || spotifyUri;
      if (seenUris.has(dedupeKey)) continue;
      seenUris.add(dedupeKey);

      let cardId;
      if (providedId) cardId = providedId;
      else {
        const existing = existsByUri.get(spotifyUri);
        cardId = existing?.id || generateCardId();
      }

      const releaseDate = data.album?.release_date || '0';
      // yearOverride: use the year printed on a physical card (original Hitster)
      // instead of Spotify's album release date.
      const year = yearOverride || parseInt(releaseDate.slice(0, 4), 10);
      const artist = (data.artists || []).map((a) => a.name).filter(Boolean).join(', ');
      const title = data.name;
      if (!Number.isInteger(year) || !artist || !title) {
        console.warn(`[enrich] Skipping malformed track ${spotifyUri}`);
        continue;
      }
      const albumImageUrl = pickAlbumImage(data.album?.images || []);

      cards.push({
        id: cardId, spotify_uri: spotifyUri, year, artist, title, album_image_url: albumImageUrl,
      });
    }

    if (cards.length === 0) {
      return res.status(400).json({
        error: 'No valid tracks found after processing input.',
        playlists_expanded: playlistsExpanded,
      });
    }

    const stmt = db.prepare(
      'INSERT OR REPLACE INTO cards (id, spotify_uri, year, artist, title, album_image_url) VALUES (?, ?, ?, ?, ?, ?)'
    );
    const tx = db.transaction((cs) => {
      for (const c of cs) {
        stmt.run(c.id, c.spotify_uri, c.year, c.artist, c.title, c.album_image_url);
      }
    });
    tx(cards);

    console.log(`[enrich] ${cards.length} cards (${cachedCount} from DB cache, no Spotify call)`);
    res.json({ inserted: cards, playlists_expanded: playlistsExpanded, from_cache: cachedCount });
  } catch (e) {
    console.error('[enrich] error:', e);
    if (e.status === 429 && e.retryAfter) res.set('Retry-After', String(e.retryAfter));
    res.status(e.status || 500).json({ error: e.message });
  }
});

// ========== Games / stats (v6) ==========

/**
 * Records a finished game. No auth — called from the Android app on the LAN.
 * Body:
 * {
 *   "started_at": 1700000000000,
 *   "ended_at":   1700001000000,
 *   "winner_player_id":  "abc",
 *   "winner_player_name": "Anna",
 *   "win_target": 5,
 *   "cards_per_player": 5,
 *   "players": [
 *     { "id": "abc", "name": "Anna", "score": 5 },
 *     { "id": "def", "name": "Béla", "score": 3 }
 *   ]
 * }
 */
app.post('/games', (req, res) => {
  const b = req.body || {};
  if (!Number.isFinite(b.started_at) || !Number.isFinite(b.ended_at)) {
    return res.status(400).json({ error: 'started_at and ended_at must be numbers (millis)' });
  }
  if (!Array.isArray(b.players) || b.players.length === 0) {
    return res.status(400).json({ error: 'players array required' });
  }
  for (const p of b.players) {
    if (!p || typeof p.id !== 'string' || typeof p.name !== 'string') {
      return res.status(400).json({ error: 'each player needs string id and name', player: p });
    }
  }

  const insertGame = db.prepare(`
    INSERT INTO games (started_at, ended_at, winner_player_id, winner_player_name, win_target, cards_per_player)
    VALUES (?, ?, ?, ?, ?, ?)
  `);
  const insertPlayer = db.prepare(`
    INSERT INTO game_players (game_id, player_id, player_name, final_score, is_winner)
    VALUES (?, ?, ?, ?, ?)
  `);

  try {
    const tx = db.transaction(() => {
      const result = insertGame.run(
        b.started_at,
        b.ended_at,
        b.winner_player_id || null,
        b.winner_player_name || null,
        Number.isFinite(b.win_target) ? b.win_target : 5,
        Number.isFinite(b.cards_per_player) ? b.cards_per_player : 5,
      );
      const gameId = result.lastInsertRowid;
      for (const p of b.players) {
        insertPlayer.run(
          gameId,
          p.id,
          p.name,
          Number.isFinite(p.score) ? p.score : 0,
          p.id === b.winner_player_id ? 1 : 0,
        );
      }
      return gameId;
    });
    const gameId = tx();
    res.json({ ok: true, game_id: Number(gameId) });
  } catch (e) {
    console.error('[games] insert error:', e);
    res.status(500).json({ error: e.message });
  }
});

app.get('/games', (req, res) => {
  const limit = Math.min(parseInt(req.query.limit, 10) || 20, 100);
  const games = db.prepare(`
    SELECT id, started_at, ended_at, winner_player_id, winner_player_name, win_target, cards_per_player,
           (ended_at - started_at) AS duration_ms
    FROM games
    ORDER BY ended_at DESC
    LIMIT ?
  `).all(limit);

  const getPlayers = db.prepare(`
    SELECT player_id AS id, player_name AS name, final_score AS score, is_winner
    FROM game_players
    WHERE game_id = ?
    ORDER BY final_score DESC, player_name
  `);

  for (const g of games) g.players = getPlayers.all(g.id);
  res.json({ games });
});

app.get('/games/:id', (req, res) => {
  const id = parseInt(req.params.id, 10);
  if (!Number.isFinite(id)) return res.status(400).json({ error: 'invalid id' });
  const game = db.prepare(`
    SELECT id, started_at, ended_at, winner_player_id, winner_player_name, win_target, cards_per_player,
           (ended_at - started_at) AS duration_ms
    FROM games WHERE id = ?
  `).get(id);
  if (!game) return res.status(404).json({ error: 'game not found' });
  game.players = db.prepare(`
    SELECT player_id AS id, player_name AS name, final_score AS score, is_winner
    FROM game_players WHERE game_id = ? ORDER BY final_score DESC, player_name
  `).all(id);
  res.json(game);
});

app.delete('/admin/games/:id', requireAdmin, (req, res) => {
  const r = db.prepare('DELETE FROM games WHERE id = ?').run(req.params.id);
  res.json({ deleted: r.changes });
});

app.get('/stats/leaderboard', (_req, res) => {
  const rows = db.prepare(`
    SELECT
      gp.player_id,
      gp.player_name,
      COUNT(*) AS games_played,
      COALESCE(SUM(gp.is_winner), 0) AS wins,
      COALESCE(SUM(gp.final_score), 0) AS total_score,
      ROUND(AVG(gp.final_score), 2) AS avg_score,
      MAX(gp.final_score) AS best_score,
      MAX(g.ended_at) AS last_played_at
    FROM game_players gp
    JOIN games g ON g.id = gp.game_id
    GROUP BY gp.player_id
    ORDER BY wins DESC, total_score DESC, avg_score DESC
  `).all();
  res.json({ leaderboard: rows });
});

app.get('/stats/summary', (_req, res) => {
  const total = db.prepare('SELECT COUNT(*) AS c FROM games').get().c;
  const players = db.prepare('SELECT COUNT(DISTINCT player_id) AS c FROM game_players').get().c;
  const cards = db.prepare('SELECT COUNT(*) AS c FROM cards').get().c;
  const last = db.prepare('SELECT MAX(ended_at) AS m FROM games').get().m;
  res.json({
    total_games: total,
    total_players: players,
    total_cards: cards,
    last_game_at: last,
  });
});

// ========== 404 / errors ==========

app.use((_req, res) => res.status(404).json({ error: 'not found' }));
app.use((err, _req, res, _next) => {
  console.error(err);
  res.status(500).json({ error: 'server error' });
});

const PORT = parseInt(process.env.PORT || '8080', 10);
app.listen(PORT, '0.0.0.0', () => {
  console.log(`Dzsipster server listening on :${PORT}`);
  console.log(`Spotify redirect URI: ${SPOTIFY_REDIRECT_URI}`);
  if (getSetting('spotify_refresh_token')) {
    console.log('Spotify user OAuth: connected (refresh token stored)');
  } else {
    console.log('Spotify user OAuth: NOT connected — visit /admin/spotify/login?token=YOUR_ADMIN_TOKEN');
  }
});
