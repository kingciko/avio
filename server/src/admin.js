// Admin panel API: login, licences, devices, settings, event log.
import { HttpError } from './http.js';
import { getSettings, setSetting, logEvent, DEFAULT_SETTINGS } from './db.js';
import { hashPassword, verifyPassword, sha256, randomToken, newLicenseCode, normaliseCode } from './crypto.js';
import { PLANS, licenseState, deviceState, activate } from './licensing.js';

const DAY = 86_400_000;
const SESSION_MS = 12 * 3600_000;
export const SESSION_COOKIE = 'avio_admin';

/** Creates the first admin on an empty database. Returns a generated password, if any. */
export function ensureAdmin(db, username, password) {
  if (db.prepare('SELECT COUNT(*) AS n FROM admins').get().n > 0) return null;
  const generated = password ? null : randomToken().slice(0, 20);
  db.prepare('INSERT INTO admins(username, pass_hash, created_at) VALUES(?, ?, ?)')
    .run(username || 'admin', hashPassword(password || generated), Date.now());
  return generated;
}

export function login(db, body) {
  const user = String(body.username || '').trim();
  const pass = String(body.password || '');
  const admin = db.prepare('SELECT * FROM admins WHERE username = ?').get(user);
  // Always run scrypt so timing does not reveal unknown user names.
  const ok = verifyPassword(pass, admin?.pass_hash || 'scrypt$AAAAAAAAAAAAAAAAAAAAAA==$AAAA');
  if (!admin || !ok) {
    logEvent(db, 'login_failed', user.slice(0, 40));
    throw new HttpError(401, 'login_failed');
  }
  const token = randomToken();
  const now = Date.now();
  db.prepare('DELETE FROM sessions WHERE expires_at < ?').run(now);
  db.prepare('INSERT INTO sessions(token_hash, admin_id, created_at, expires_at) VALUES(?, ?, ?, ?)')
    .run(sha256(token), admin.id, now, now + SESSION_MS);
  logEvent(db, 'login', admin.username);
  return { token, maxAge: SESSION_MS / 1000, username: admin.username };
}

export function sessionAdmin(db, token) {
  if (!token) return null;
  const row = db.prepare(`SELECT a.id, a.username, s.expires_at FROM sessions s JOIN admins a ON a.id = s.admin_id
                          WHERE s.token_hash = ?`).get(sha256(token));
  if (!row || row.expires_at < Date.now()) return null;
  return { id: row.id, username: row.username };
}

export function logout(db, token) {
  if (token) db.prepare('DELETE FROM sessions WHERE token_hash = ?').run(sha256(token));
}

export function changePassword(db, admin, body) {
  const row = db.prepare('SELECT * FROM admins WHERE id = ?').get(admin.id);
  if (!verifyPassword(String(body.current || ''), row.pass_hash)) throw new HttpError(403, 'wrong_password');
  const next = String(body.next || '');
  if (next.length < 10) throw new HttpError(400, 'password_too_short');
  db.prepare('UPDATE admins SET pass_hash = ? WHERE id = ?').run(hashPassword(next), admin.id);
  // Sign out everywhere else.
  db.prepare('DELETE FROM sessions WHERE admin_id = ?').run(admin.id);
  logEvent(db, 'password_changed', admin.username);
}

// ---------- overview

export function stats(db) {
  const now = Date.now();
  const devices = db.prepare('SELECT * FROM devices').all();
  const count = { devices: devices.length, active: 0, trial: 0, expired: 0, blocked: 0, seen24h: 0 };
  for (const d of devices) {
    count[deviceState(db, d, now).state]++;
    if (d.last_seen > now - DAY) count.seen24h++;
  }
  const lic = { total: 0, unused: 0, active: 0, expired: 0, revoked: 0 };
  for (const l of db.prepare('SELECT * FROM licenses').all()) { lic.total++; lic[licenseState(l, now)]++; }
  const recent = db.prepare('SELECT * FROM events ORDER BY id DESC LIMIT 12').all();
  // Which app and Android versions the devices of the last 30 days run.
  const since = now - 30 * DAY;
  const versions = db.prepare(`SELECT IFNULL(app_version, '?') AS name, COUNT(*) AS n FROM devices
      WHERE last_seen > ? GROUP BY 1 ORDER BY n DESC LIMIT 15`).all(since);
  const android = db.prepare(`SELECT IFNULL(android, '?') AS name, COUNT(*) AS n FROM devices
      WHERE last_seen > ? GROUP BY 1 ORDER BY n DESC LIMIT 15`).all(since);
  const reports = db.prepare('SELECT COUNT(*) AS n FROM reports WHERE at > ?').get(now - 7 * DAY).n;
  return { devices: count, licenses: lic, recent, versions, android, reports };
}

// ---------- licences

function licenseRow(db, l, now = Date.now()) {
  const devices = db.prepare('SELECT device_id, model, last_seen FROM devices WHERE license_id = ? ORDER BY last_seen DESC')
    .all(l.id);
  return { ...l, state: licenseState(l, now), devices };
}

export function listLicenses(db, query) {
  const q = `%${String(query.q || '').trim()}%`;
  const rows = db.prepare(`SELECT l.* FROM licenses l
      WHERE l.code LIKE ? OR IFNULL(l.customer,'') LIKE ? OR IFNULL(l.note,'') LIKE ?
         OR EXISTS (SELECT 1 FROM devices d WHERE d.license_id = l.id AND d.device_id LIKE ?)
      ORDER BY l.id DESC LIMIT 2000`).all(q, q, q, q);
  const now = Date.now();
  const filter = String(query.state || '');
  return rows.map((l) => licenseRow(db, l, now)).filter((l) => !filter || l.state === filter);
}

export function createLicenses(db, body) {
  const plan = String(body.plan || '');
  if (!(plan in PLANS)) throw new HttpError(400, 'bad_plan');
  let days = PLANS[plan].days;
  if (plan === 'days') {
    days = parseInt(body.days, 10);
    if (!(days >= 1 && days <= 3650)) throw new HttpError(400, 'bad_days');
  }
  const count = Math.min(500, Math.max(1, parseInt(body.count, 10) || 1));
  const maxDevices = Math.min(20, Math.max(1, parseInt(body.max_devices, 10) || 1));
  const customer = String(body.customer || '').trim().slice(0, 120) || null;
  const note = String(body.note || '').trim().slice(0, 500) || null;
  const insert = db.prepare(`INSERT INTO licenses(code, plan, duration_days, max_devices, customer, note, created_at)
                             VALUES(?, ?, ?, ?, ?, ?, ?)`);
  const codes = [];
  db.exec('BEGIN');
  try {
    while (codes.length < count) {
      const code = newLicenseCode();
      try { insert.run(code, plan, days, maxDevices, customer, note, Date.now()); codes.push(code); }
      catch (e) { if (!String(e.message).includes('UNIQUE')) throw e; }
    }
    db.exec('COMMIT');
  } catch (e) { db.exec('ROLLBACK'); throw e; }
  logEvent(db, 'licenses_created', `${count} × ${plan}${plan === 'days' ? ` (${days} Tage)` : ''}`);
  return codes;
}

export function updateLicense(db, id, body) {
  const lic = db.prepare('SELECT * FROM licenses WHERE id = ?').get(id);
  if (!lic) throw new HttpError(404, 'not_found');
  const now = Date.now();
  switch (body.action) {
    case 'revoke':
      db.prepare('UPDATE licenses SET revoked = 1 WHERE id = ?').run(id); break;
    case 'restore':
      db.prepare('UPDATE licenses SET revoked = 0 WHERE id = ?').run(id); break;
    case 'extend': {
      const days = parseInt(body.days, 10);
      if (!(days >= 1 && days <= 3650)) throw new HttpError(400, 'bad_days');
      if (lic.duration_days == null && lic.plan !== 'days' && lic.expires_at == null) throw new HttpError(400, 'lifetime');
      if (!lic.activated_at) {
        db.prepare('UPDATE licenses SET duration_days = duration_days + ? WHERE id = ?').run(days, id);
      } else {
        const base = Math.max(now, lic.expires_at ?? now);
        db.prepare('UPDATE licenses SET expires_at = ? WHERE id = ?').run(base + days * DAY, id);
      }
      break;
    }
    case 'edit': {
      const maxDevices = Math.min(20, Math.max(1, parseInt(body.max_devices, 10) || lic.max_devices));
      db.prepare('UPDATE licenses SET customer = ?, note = ?, max_devices = ? WHERE id = ?')
        .run(String(body.customer ?? lic.customer ?? '').trim().slice(0, 120) || null,
          String(body.note ?? lic.note ?? '').trim().slice(0, 500) || null, maxDevices, id);
      break;
    }
    default: throw new HttpError(400, 'bad_action');
  }
  logEvent(db, 'license_' + body.action, lic.code + (body.days ? ` +${body.days} Tage` : ''));
  return licenseRow(db, db.prepare('SELECT * FROM licenses WHERE id = ?').get(id));
}

export function deleteLicense(db, id) {
  const lic = db.prepare('SELECT * FROM licenses WHERE id = ?').get(id);
  if (!lic) throw new HttpError(404, 'not_found');
  db.prepare('DELETE FROM licenses WHERE id = ?').run(id);
  logEvent(db, 'license_deleted', lic.code);
}

export function licensesCsv(db) {
  const esc = (v) => `"${String(v ?? '').replace(/"/g, '""')}"`;
  const date = (ms) => (ms ? new Date(ms).toISOString().slice(0, 10) : '');
  const lines = ['Code;Plan;Tage;Geraete max;Status;Kunde;Notiz;Erstellt;Aktiviert;Ablauf;Geraete'];
  for (const l of listLicenses(db, {})) {
    lines.push([l.code, l.plan, l.duration_days ?? '', l.max_devices, l.state, l.customer, l.note,
      date(l.created_at), date(l.activated_at), date(l.expires_at), l.devices.map((d) => d.device_id).join(' ')]
      .map(esc).join(';'));
  }
  return '﻿' + lines.join('\r\n');
}

// ---------- devices

/** IP history of one device with place and provider (when the geo data is there). */
export function deviceIps(db, id, geo) {
  return db.prepare('SELECT ip, first_at, last_at, hits FROM device_ips WHERE device_id = ? ORDER BY last_at DESC')
    .all(id).map((r) => ({ ...r, geo: geo?.lookup(r.ip) || null }));
}

export function listDevices(db, query, geo = null) {
  const q = `%${String(query.q || '').trim()}%`;
  const rows = db.prepare(`SELECT d.*, l.code AS license_code FROM devices d LEFT JOIN licenses l ON l.id = d.license_id
      WHERE d.device_id LIKE ? OR IFNULL(d.model,'') LIKE ? OR IFNULL(d.note,'') LIKE ? OR IFNULL(l.code,'') LIKE ?
         OR IFNULL(l.customer,'') LIKE ? OR IFNULL(d.last_ip,'') LIKE ?
      ORDER BY d.last_seen DESC LIMIT 2000`).all(q, q, q, q, q, q);
  const now = Date.now();
  const filter = String(query.state || '');
  return rows.map((d) => {
    const s = deviceState(db, d, now);
    const { secret_hash, ...rest } = d;
    return { ...rest, state: s.state, until: s.until, plan: s.plan, geo: d.last_ip ? geo?.lookup(d.last_ip) || null : null };
  }).filter((d) => !filter || d.state === filter);
}

export function updateDevice(db, id, body) {
  const dev = db.prepare('SELECT * FROM devices WHERE id = ?').get(id);
  if (!dev) throw new HttpError(404, 'not_found');
  const now = Date.now();
  switch (body.action) {
    case 'block': db.prepare('UPDATE devices SET blocked = 1 WHERE id = ?').run(id); break;
    case 'unblock': db.prepare('UPDATE devices SET blocked = 0 WHERE id = ?').run(id); break;
    case 'unbind': db.prepare('UPDATE devices SET license_id = NULL WHERE id = ?').run(id); break;
    case 'trial': {
      const days = parseInt(body.days, 10);
      if (!(days >= 0 && days <= 365)) throw new HttpError(400, 'bad_days');
      db.prepare('UPDATE devices SET trial_until = ? WHERE id = ?').run(now + days * DAY, id);
      break;
    }
    case 'note':
      db.prepare('UPDATE devices SET note = ? WHERE id = ?').run(String(body.note || '').trim().slice(0, 500) || null, id);
      break;
    case 'message':
      // Shown as a banner in this app only (empty = the message for all apps again).
      db.prepare('UPDATE devices SET message = ? WHERE id = ?').run(String(body.message || '').trim().slice(0, 500) || null, id);
      break;
    case 'grant': {
      // A licence made by the admin and put straight on this device.
      const plan = String(body.plan || '');
      if (!(plan in PLANS)) throw new HttpError(400, 'bad_plan');
      let days = PLANS[plan].days;
      if (plan === 'days') {
        days = parseInt(body.days, 10);
        if (!(days >= 1 && days <= 3650)) throw new HttpError(400, 'bad_days');
      }
      let code;
      for (;;) {
        code = newLicenseCode();
        try {
          db.prepare(`INSERT INTO licenses(code, plan, duration_days, max_devices, customer, note, created_at)
                      VALUES(?, ?, ?, 1, NULL, ?, ?)`)
            .run(code, plan, days, String(body.note || 'Vom Admin vergeben').slice(0, 500), Date.now());
          break;
        } catch (e) { if (!String(e.message).includes('UNIQUE')) throw e; }
      }
      activate(db, { device_id: dev.device_id, code });
      logEvent(db, 'device_grant', `${dev.device_id} ← ${code}`);
      return { code };
    }
    case 'assign': {
      // An existing (self-made) code is activated on this device.
      const code = normaliseCode(body.code);
      if (!code) throw new HttpError(400, 'bad_code');
      activate(db, { device_id: dev.device_id, code });
      return { code };
    }
    case 'reset_secret':
      // Lets a reinstalled app (new secret) take over the same id on its next start.
      db.prepare("UPDATE devices SET secret_hash = '', sign_key = NULL WHERE id = ?").run(id);
      break;
    default: throw new HttpError(400, 'bad_action');
  }
  logEvent(db, 'device_' + body.action, dev.device_id + (body.days != null ? ` (${body.days} Tage)` : ''));
}

export function deleteDevice(db, id) {
  const dev = db.prepare('SELECT * FROM devices WHERE id = ?').get(id);
  if (!dev) throw new HttpError(404, 'not_found');
  db.prepare('DELETE FROM devices WHERE id = ?').run(id);
  logEvent(db, 'device_deleted', dev.device_id);
}

// ---------- settings & log

export function readSettings(db, publicKey) {
  return { ...getSettings(db), public_key: publicKey };
}

export function writeSettings(db, body) {
  for (const key of Object.keys(DEFAULT_SETTINGS)) {
    if (!(key in body)) continue;
    let value = String(body[key] ?? '').trim();
    if (key === 'trial_days') {
      const n = parseInt(value, 10);
      if (!(n >= 0 && n <= 90)) throw new HttpError(400, 'bad_days');
      value = String(n);
    }
    if (key === 'shop_url' && value && !/^https:\/\/\S+$/.test(value)) throw new HttpError(400, 'bad_url');
    if (key.startsWith('price_') && key !== 'price_note' && value) {
      const n = Number(value.replace(',', '.'));
      if (!(n >= 0.5 && n <= 10000)) throw new HttpError(400, 'bad_price');
      value = n.toFixed(2);
    }
    if (key === 'currency') {
      value = value.toLowerCase();
      if (!/^[a-z]{3}$/.test(value)) throw new HttpError(400, 'bad_currency');
    }
    setSetting(db, key, value.slice(0, 500));
  }
  logEvent(db, 'settings_changed', null);
}

export function events(db, limit) {
  return db.prepare('SELECT * FROM events ORDER BY id DESC LIMIT ?').all(Math.min(1000, Math.max(1, limit || 200)));
}
