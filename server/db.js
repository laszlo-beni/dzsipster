import Database from 'better-sqlite3';
import fs from 'node:fs';
import path from 'node:path';

const DB_PATH = process.env.DB_PATH || './data/hitster.db';

// Ensure directory exists
const dir = path.dirname(DB_PATH);
if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });

export const db = new Database(DB_PATH);

export function initDb() {
  db.pragma('journal_mode = WAL');
  db.pragma('foreign_keys = ON');

  // ----- cards (existing) -----
  db.exec(`
    CREATE TABLE IF NOT EXISTS cards (
      id TEXT PRIMARY KEY,
      spotify_uri TEXT NOT NULL UNIQUE,
      year INTEGER NOT NULL,
      artist TEXT NOT NULL,
      title TEXT NOT NULL,
      created_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
    );
  `);

  // Migration: add album_image_url if missing (from earlier batch)
  const cols = db.prepare(`PRAGMA table_info(cards)`).all();
  if (!cols.some((c) => c.name === 'album_image_url')) {
    console.log('Migration: adding album_image_url column to cards');
    db.exec(`ALTER TABLE cards ADD COLUMN album_image_url TEXT`);
  }

  // Migration: allow several cards (ids) to point at the same Spotify track.
  // Original Hitster sets overlap, and each physical card needs its own id.
  const cardsSql = db.prepare(
    "SELECT sql FROM sqlite_master WHERE type='table' AND name='cards'"
  ).get()?.sql || '';
  if (/spotify_uri\s+TEXT\s+NOT\s+NULL\s+UNIQUE/i.test(cardsSql)) {
    console.log('Migration: removing UNIQUE constraint on cards.spotify_uri');
    db.exec(`
      BEGIN;
      CREATE TABLE cards_new (
        id TEXT PRIMARY KEY,
        spotify_uri TEXT NOT NULL,
        year INTEGER NOT NULL,
        artist TEXT NOT NULL,
        title TEXT NOT NULL,
        created_at INTEGER NOT NULL DEFAULT (strftime('%s','now')),
        album_image_url TEXT
      );
      INSERT INTO cards_new (id, spotify_uri, year, artist, title, created_at, album_image_url)
        SELECT id, spotify_uri, year, artist, title, created_at, album_image_url FROM cards;
      DROP TABLE cards;
      ALTER TABLE cards_new RENAME TO cards;
      COMMIT;
    `);
  }
  db.exec('CREATE INDEX IF NOT EXISTS idx_cards_spotify_uri ON cards(spotify_uri)');

  // ----- app_settings (v6) -----
  // Key/value store for things like the Spotify user refresh token.
  db.exec(`
    CREATE TABLE IF NOT EXISTS app_settings (
      key TEXT PRIMARY KEY,
      value TEXT NOT NULL,
      updated_at INTEGER NOT NULL DEFAULT (strftime('%s','now'))
    );
  `);

  // ----- games + game_players (v6) -----
  db.exec(`
    CREATE TABLE IF NOT EXISTS games (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      started_at INTEGER NOT NULL,
      ended_at INTEGER NOT NULL,
      winner_player_id TEXT,
      winner_player_name TEXT,
      win_target INTEGER NOT NULL,
      cards_per_player INTEGER NOT NULL
    );

    CREATE TABLE IF NOT EXISTS game_players (
      game_id INTEGER NOT NULL,
      player_id TEXT NOT NULL,
      player_name TEXT NOT NULL,
      final_score INTEGER NOT NULL,
      is_winner INTEGER NOT NULL DEFAULT 0,
      PRIMARY KEY (game_id, player_id),
      FOREIGN KEY (game_id) REFERENCES games(id) ON DELETE CASCADE
    );

    CREATE INDEX IF NOT EXISTS idx_game_players_player ON game_players(player_id);
    CREATE INDEX IF NOT EXISTS idx_games_ended_at ON games(ended_at DESC);
  `);

  console.log(`DB ready at ${DB_PATH}`);
}

export function getSetting(key) {
  const row = db.prepare('SELECT value FROM app_settings WHERE key = ?').get(key);
  return row?.value ?? null;
}

export function setSetting(key, value) {
  db.prepare(`
    INSERT INTO app_settings (key, value, updated_at) VALUES (?, ?, strftime('%s','now'))
    ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = strftime('%s','now')
  `).run(key, value);
}

export function deleteSetting(key) {
  db.prepare('DELETE FROM app_settings WHERE key = ?').run(key);
}
