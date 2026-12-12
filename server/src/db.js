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
    CREATE TABLE IF NOT EXISTS portal_sessions (
      token_hash TEXT PRIMARY KEY, device_id INTEGER NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
      created_at INTEGER NOT NULL, expires_at INTEGER NOT NULL
    );
    -- End-to-end encrypted items (playlists, media servers) waiting for the app.
    -- The server cannot read "blob"; rows are deleted once the app picked them up.
    CREATE TABLE IF NOT EXISTS inbox (
      id INTEGER PRIMARY KEY, device_id INTEGER NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
      kind TEXT NOT NULL, label TEXT NOT NULL, blob TEXT NOT NULL, created_at INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS inbox_device ON inbox(device_id);
    -- Shop orders (Stripe Checkout). A paid order creates and activates a licence.
    CREATE TABLE IF NOT EXISTS orders (
      id INTEGER PRIMARY KEY,
      session_id TEXT NOT NULL UNIQUE,
      device_id TEXT NOT NULL,
      plan TEXT NOT NULL,
      amount INTEGER NOT NULL,          -- smallest unit (cents)
      currency TEXT NOT NULL,
      status TEXT NOT NULL,             -- open | paid | failed | expired
      email TEXT,
      license_code TEXT,
      created_at INTEGER NOT NULL,
      paid_at INTEGER
    );
    CREATE INDEX IF NOT EXISTS orders_device ON orders(device_id);
  `);
  // Columns added after the first release.
  const cols = db.prepare('PRAGMA table_info(devices)').all().map((c) => c.name);
  if (!cols.includes('key_hash')) db.exec('ALTER TABLE devices ADD COLUMN key_hash TEXT');
  if (!cols.includes('enc_key')) db.exec('ALTER TABLE devices ADD COLUMN enc_key TEXT');
  if (!cols.includes('key_fails')) db.exec('ALTER TABLE devices ADD COLUMN key_fails INTEGER NOT NULL DEFAULT 0');
  const orderCols = db.prepare('PRAGMA table_info(orders)').all().map((c) => c.name);
  if (!orderCols.includes('payment_intent')) db.exec('ALTER TABLE orders ADD COLUMN payment_intent TEXT');
  if (!cols.includes('sign_key')) db.exec('ALTER TABLE devices ADD COLUMN sign_key TEXT');
  if (!cols.includes('key_locked_until')) db.exec('ALTER TABLE devices ADD COLUMN key_locked_until INTEGER NOT NULL DEFAULT 0');
  if (!cols.includes('last_ip')) db.exec('ALTER TABLE devices ADD COLUMN last_ip TEXT');
  // Addresses a device reported from (latest few), for the admin panel.
  db.exec(`CREATE TABLE IF NOT EXISTS device_ips (
      device_id INTEGER NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
      ip TEXT NOT NULL, first_at INTEGER NOT NULL, last_at INTEGER NOT NULL, hits INTEGER NOT NULL DEFAULT 1,
      PRIMARY KEY (device_id, ip)
    )`);
  if (!cols.includes('message')) db.exec('ALTER TABLE devices ADD COLUMN message TEXT');
  if (!cols.includes('android')) db.exec('ALTER TABLE devices ADD COLUMN android TEXT');
  // Crashes and playback errors the apps report (no stream addresses, no personal data).
  db.exec(`CREATE TABLE IF NOT EXISTS reports (
      id INTEGER PRIMARY KEY,
      device_id INTEGER NOT NULL REFERENCES devices(id) ON DELETE CASCADE,
      first_at INTEGER NOT NULL, at INTEGER NOT NULL, count INTEGER NOT NULL DEFAULT 1,
      kind TEXT NOT NULL, app_version TEXT, android TEXT, model TEXT, title TEXT NOT NULL, detail TEXT
    );
    CREATE INDEX IF NOT EXISTS reports_at ON reports(at);`);
  return db;
}

export const DEFAULT_SETTINGS = {
  trial_days: '7',
  app_message: '',          // banner shown in the app ("" = none)
  shop_url: '',             // where to buy a licence; linked on the activation page
  contact: '',              // contact shown on the activation page
  // Shop: prices in the shop currency ("4.99"); empty = plan not offered.
  price_month: '',
  price_year: '',
  price_lifetime: '',
  currency: 'eur',
  price_note: 'inkl. MwSt.' // shown under the prices (e.g. "Kleinunternehmer, keine MwSt. nach § 19 UStG")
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
