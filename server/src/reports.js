// Crash and playback error reports from the apps, shown in the admin panel.
// The app removes stream addresses and log-ins before sending; the server
// additionally cuts anything that still looks like a URL.
import { HttpError } from './http.js';
import { deviceBySecret } from './licensing.js';

const KINDS = new Set(['crash', 'playback', 'error']);
const KEEP = 5000;
const PER_DEVICE_DAY = 50;
const DAY = 86_400_000;

export function clean(value, max) {
  return String(value ?? '')
    .replace(/[a-z][a-z0-9+.-]*:\/\/[^\s"'<>]+/gi, '<url>')
    .replace(/(password|username|token|key)=[^&\s]+/gi, '$1=…')
    .replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, '')
    .slice(0, max);
}

/** Stores one report; the same error of a device within a day only counts up. */
export function addReport(db, body, signed = null) {
  const device = deviceBySecret(db, body, signed);
  const kind = String(body.kind || '');
  if (!KINDS.has(kind)) throw new HttpError(400, 'bad_kind');
  const title = clean(body.title, 300).trim();
  if (!title) throw new HttpError(400, 'bad_title');
  const detail = clean(body.detail, 8000) || null;
  const version = clean(body.app_version, 30) || device.app_version || null;
  const android = clean(body.android, 20) || device.android || null;
  const now = Date.now();
  const same = db.prepare(`SELECT id FROM reports WHERE device_id = ? AND kind = ? AND title = ? AND IFNULL(app_version,'') = IFNULL(?, '')
      AND at > ? ORDER BY id DESC LIMIT 1`).get(device.id, kind, title, version, now - DAY);
  if (same) {
    db.prepare('UPDATE reports SET count = count + 1, at = ?, detail = IFNULL(?, detail) WHERE id = ?').run(now, detail, same.id);
    return { ok: true };
  }
  const today = db.prepare('SELECT COUNT(*) AS n FROM reports WHERE device_id = ? AND first_at > ?').get(device.id, now - DAY).n;
  if (today >= PER_DEVICE_DAY) return { ok: true, dropped: true };
  db.prepare(`INSERT INTO reports(device_id, first_at, at, kind, app_version, android, model, title, detail)
      VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)`).run(device.id, now, now, kind, version, android, device.model, title, detail);
  db.prepare('DELETE FROM reports WHERE id NOT IN (SELECT id FROM reports ORDER BY at DESC LIMIT ?)').run(KEEP);
  return { ok: true };
}

/** Newest reports first, optionally filtered. */
export function listReports(db, query = {}) {
  const q = `%${String(query.q || '').trim()}%`;
  const kind = String(query.kind || '');
  return db.prepare(`SELECT r.*, d.device_id AS device FROM reports r JOIN devices d ON d.id = r.device_id
      WHERE (? = '' OR r.kind = ?) AND (r.title LIKE ? OR IFNULL(r.detail,'') LIKE ? OR d.device_id LIKE ?
        OR IFNULL(r.model,'') LIKE ? OR IFNULL(r.app_version,'') LIKE ?)
      ORDER BY r.at DESC LIMIT 500`).all(kind, kind, q, q, q, q, q);
}

export function deleteReports(db, id = null) {
  if (id == null) db.prepare('DELETE FROM reports').run();
  else db.prepare('DELETE FROM reports WHERE id = ?').run(id);
  return { ok: true };
}
