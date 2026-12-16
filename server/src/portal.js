// Customer portal: sign in with device id + device key (both shown in the app),
// see the licence, activate a code, and send playlists / media servers to the
// app. Those are encrypted in the browser for this one device – the server
// only passes them on and deletes them once the app picked them up.
import { HttpError } from './http.js';
import { logEvent } from './db.js';
import { normaliseDeviceId, normaliseDeviceKey, sha256, randomToken } from './crypto.js';
import { deviceState, activate } from './licensing.js';

const SESSION_MS = 2 * 3600_000;
const MAX_FAILS = 10;
const LOCK_MS = 30 * 60_000;
export const PORTAL_COOKIE = 'avio_portal';

export function portalLogin(db, body) {
  const deviceId = normaliseDeviceId(body.device_id);
  const key = normaliseDeviceKey(body.device_key);
  if (!deviceId || !key) throw new HttpError(400, 'bad_login');
  const device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  const now = Date.now();
  if (!device || !device.key_hash) throw new HttpError(401, 'login_failed');
  if (device.key_locked_until > now) throw new HttpError(429, 'too_many_requests', String(Math.ceil((device.key_locked_until - now) / 1000)));
  if (device.key_hash !== sha256(key)) {
    const fails = device.key_fails + 1;
    db.prepare('UPDATE devices SET key_fails = ?, key_locked_until = ? WHERE id = ?')
      .run(fails >= MAX_FAILS ? 0 : fails, fails >= MAX_FAILS ? now + LOCK_MS : 0, device.id);
    if (fails >= MAX_FAILS) logEvent(db, 'portal_locked', deviceId);
    throw new HttpError(401, 'login_failed');
  }
  db.prepare('UPDATE devices SET key_fails = 0 WHERE id = ?').run(device.id);
  db.prepare('DELETE FROM portal_sessions WHERE expires_at < ?').run(now);
  const token = randomToken();
  db.prepare('INSERT INTO portal_sessions(token_hash, device_id, created_at, expires_at) VALUES(?, ?, ?, ?)')
    .run(sha256(token), device.id, now, now + SESSION_MS);
  logEvent(db, 'portal_login', deviceId);
  return { token, maxAge: SESSION_MS / 1000 };
}

export function portalDevice(db, token) {
  if (!token) throw new HttpError(401, 'login_required');
  const row = db.prepare(`SELECT d.* , s.expires_at AS session_end FROM portal_sessions s JOIN devices d ON d.id = s.device_id
                          WHERE s.token_hash = ?`).get(sha256(token));
  if (!row || row.session_end < Date.now()) throw new HttpError(401, 'login_required');
  return row;
}

export function portalLogout(db, token) {
  if (token) db.prepare('DELETE FROM portal_sessions WHERE token_hash = ?').run(sha256(token));
}

export function portalMe(db, device) {
  const s = deviceState(db, device);
  const pending = db.prepare('SELECT id, kind, label, created_at FROM inbox WHERE device_id = ? ORDER BY id DESC').all(device.id);
  return {
    device_id: device.device_id, model: device.model, app_version: device.app_version, last_seen: device.last_seen,
    state: s.state, until: s.until, plan: s.plan,
    enc_key: device.enc_key || null,
    pending
  };
}

export function portalActivate(db, device, body) {
  return activate(db, { device_id: device.device_id, code: body.code });
}

// IPTV-only edition: playlists only (no Jellyfin / Emby).
const KINDS = new Set(['playlist']);

export function portalSend(db, device, body) {
  const kind = String(body.kind || '');
  if (!KINDS.has(kind)) throw new HttpError(400, 'bad_kind');
  if (!device.enc_key) throw new HttpError(409, 'app_too_old');
  const label = String(body.label || '').trim().slice(0, 80);
  if (!label) throw new HttpError(400, 'bad_label');
  const blob = body.blob;
  // Only the encrypted envelope is accepted – never plain credentials.
  if (!blob || typeof blob !== 'object' || typeof blob.epk !== 'string' || typeof blob.iv !== 'string' ||
      typeof blob.ct !== 'string' || blob.ct.length > 8000) throw new HttpError(400, 'bad_blob');
  const count = db.prepare('SELECT COUNT(*) AS n FROM inbox WHERE device_id = ?').get(device.id).n;
  if (count >= 20) throw new HttpError(409, 'inbox_full');
  db.prepare('INSERT INTO inbox(device_id, kind, label, blob, created_at) VALUES(?, ?, ?, ?, ?)')
    .run(device.id, kind, label, JSON.stringify({ epk: blob.epk, iv: blob.iv, ct: blob.ct }), Date.now());
  logEvent(db, 'portal_send', `${device.device_id} · ${kind}`);
  return portalMe(db, device);
}

export function portalDelete(db, device, id) {
  db.prepare('DELETE FROM inbox WHERE id = ? AND device_id = ?').run(id, device.id);
  return portalMe(db, device);
}
