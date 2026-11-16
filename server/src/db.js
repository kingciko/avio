// SQLite storage (built into Node 22) – one file in DATA_DIR.
import { DatabaseSync } from 'node:sqlite';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';

export function openDb(dataDir) {
  mkdirSync(dataDir, { recursive: true });
  const db = new DatabaseSync(join(dataDir, 'avio.db'));
  db.exec(`
    PRAGMA journal_mode = WAL;
    PRAGMA foreign_keys = ON;
    CREATE TABLE IF NOT EXISTS licenses (
      id            INTEGER PRIMARY KEY,
      code          TEXT NOT NULL UNIQUE,
      plan          TEXT NOT NULL,            -- month | year | lifetime | days
      duration_days INTEGER,                  -- NULL = lifetime
      max_devices   INTEGER NOT NULL DEFAULT 1,
      customer      TEXT,
      note          TEXT,
      revoked       INTEGER NOT NULL DEFAULT 0,
      created_at    INTEGER NOT NULL,
      activated_at  INTEGER,
      expires_at    INTEGER                   -- set on first activation; NULL = never
    );
    CREATE TABLE IF NOT EXISTS devices (
      id            INTEGER PRIMARY KEY,
      device_id     TEXT NOT NULL UNIQUE,     -- shown in the app, e.g. K7Q2-9XFA-3MDP
      secret_hash   TEXT NOT NULL,            -- sha256 of the device secret
      model         TEXT,
      app_version   TEXT,
      first_seen    INTEGER NOT NULL,
      last_seen     INTEGER NOT NULL,
      trial_until   INTEGER NOT NULL,
      license_id    INTEGER REFERENCES licenses(id) ON DELETE SET NULL,
      blocked       INTEGER NOT NULL DEFAULT 0,
      note          TEXT
    );
    CREATE INDEX IF NOT EXISTS devices_license ON devices(license_id);
    CREATE TABLE IF NOT EXISTS settings (key TEXT PRIMARY KEY, value TEXT NOT NULL);
    CREATE TABLE IF NOT EXISTS admins (
      id INTEGER PRIMARY KEY, username TEXT NOT NULL UNIQUE, pass_hash TEXT NOT NULL, created_at INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS sessions (
      token_hash TEXT PRIMARY KEY, admin_id INTEGER NOT NULL REFERENCES admins(id) ON DELETE CASCADE,
      created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL
    );
    CREATE TABLE IF NOT EXISTS events (
      id INTEGER PRIMARY KEY, at INTEGER NOT NULL, kind TEXT NOT NULL, detail TEXT
    );
    CREATE INDEX IF NOT EXISTS events_at ON events(at);
  `);
  return db;
}

export const DEFAULT_SETTINGS = {
  trial_days: '7',
  app_message: '',          // banner shown in the app ("" = none)
  shop_url: '',             // where to buy a licence; linked on the activation page
  contact: ''               // contact shown on the activation page
};

export function getSettings(db) {
  const out = { ...DEFAULT_SETTINGS };
  for (const row of db.prepare('SELECT key, value FROM settings').all()) out[row.key] = row.value;
  return out;
}

export function setSetting(db, key, value) {
  if (!(key in DEFAULT_SETTINGS)) throw new Error('unknown setting');
  db.prepare('INSERT INTO settings(key, value) VALUES(?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value')
    .run(key, String(value));
}

export function logEvent(db, kind, detail) {
  db.prepare('INSERT INTO events(at, kind, detail) VALUES(?, ?, ?)').run(Date.now(), kind, detail ?? null);
  // Keep only the newest 5000 entries.
  db.prepare('DELETE FROM events WHERE id <= (SELECT MAX(id) FROM events) - 5000').run();
}
