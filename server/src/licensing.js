// Device registration, licence status and activation – the part the app and
// the public activation page talk to.
import { isIP } from 'node:net';
import { HttpError } from './http.js';
import { getSettings, logEvent } from './db.js';
import { normaliseCode, normaliseDeviceId, normaliseDeviceKey, sha256 } from './crypto.js';
import { createPublicKey, verify as verifySig, createHash as createHashRaw } from 'node:crypto';

// ---------- request signatures of the app
//
// The app keeps an ECDSA P-256 key in the Android Keystore (it never leaves
// the device). It registers the public key once (together with the device
// secret, over TLS); afterwards every request carries a signature over
// method, path, device id, time, a random nonce and the body hash – the
// secret is no longer sent, and a recorded request cannot be replayed.
const MAX_SKEW_MS = 5 * 60_000;
const seenNonces = new Map();
setInterval(() => {
  const now = Date.now();
  for (const [k, until] of seenNonces) if (until < now) seenNonces.delete(k);
}, 60_000).unref();

function validSignKey(value) {
  const v = String(value || '');
  if (!/^[A-Za-z0-9+/=]{80,200}$/.test(v)) return null;
  try {
    const key = createPublicKey({ key: Buffer.from(v, 'base64'), format: 'der', type: 'spki' });
    return key.asymmetricKeyType === 'ec' && key.asymmetricKeyDetails?.namedCurve === 'prime256v1' ? v : null;
  } catch { return null; }
}

/**
 * Checks a signed request. Returns the device, null when the request is not
 * signed (caller decides about the secret fallback), or throws.
 */
/** Store edition (iptv-only): no licence codes or trials on the server. */
const STORE_EDITION = process.env.STORE_EDITION !== '0';

export function signedDevice(db, req, raw, path) {
  const deviceId = normaliseDeviceId(req.headers['x-avio-device']);
  const sig = req.headers['x-avio-signature'];
  if (!deviceId || !sig) return null;
  const ts = Number(req.headers['x-avio-time']);
  const nonce = String(req.headers['x-avio-nonce'] || '');
  if (!Number.isFinite(ts) || Math.abs(Date.now() - ts) > MAX_SKEW_MS) throw new HttpError(401, 'bad_time');
  if (!/^[A-Za-z0-9_-]{16,64}$/.test(nonce)) throw new HttpError(401, 'bad_signature');
  const device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  if (!device || !device.sign_key) throw new HttpError(403, 'device_mismatch');
  const message = [req.method, path, deviceId, String(ts), nonce, sha256Buffer(raw)].join('\n');
  let ok = false;
  try {
    const key = createPublicKey({ key: Buffer.from(device.sign_key, 'base64'), format: 'der', type: 'spki' });
    ok = verifySig('sha256', Buffer.from(message, 'utf8'), key, Buffer.from(String(sig), 'base64'));
  } catch { ok = false; }
  if (!ok) throw new HttpError(403, 'device_mismatch');
  const nonceKey = deviceId + ':' + nonce;
  if (seenNonces.has(nonceKey)) throw new HttpError(401, 'replay');
  seenNonces.set(nonceKey, ts + MAX_SKEW_MS * 2);
  return device;
}

function sha256Buffer(buf) {
  return createHashRaw('sha256').update(buf).digest('hex');
}

const DAY = 86_400_000;

export const PLANS = {
  month: { label: 'Monat', days: 30 },
  year: { label: 'Jahr', days: 365 },
  lifetime: { label: 'Lifetime', days: null },
  days: { label: 'Tage', days: null }          // free number of days (e.g. gifts, tests)
};

/** Current state of a licence: unused | active | expired | revoked. */
export function licenseState(lic, now = Date.now()) {
  if (!lic) return null;
  if (lic.revoked) return 'revoked';
  if (!lic.activated_at) return 'unused';
  if (lic.expires_at != null && lic.expires_at <= now) return 'expired';
  return 'active';
}

/** State of a device for the app: active | trial | expired | blocked. */
export function deviceState(db, device, now = Date.now()) {
  if (device.blocked) return { state: 'blocked', until: null, plan: null };
  // Store edition: the full version is bought in the app (Google Play); every known device is active.
  if (STORE_EDITION) return { state: 'active', until: null, plan: 'store' };
  const lic = device.license_id ? db.prepare('SELECT * FROM licenses WHERE id = ?').get(device.license_id) : null;
  const ls = licenseState(lic, now);
  if (ls === 'active') return { state: 'active', until: lic.expires_at ?? null, plan: lic.plan };
  if (device.trial_until > now) return { state: 'trial', until: device.trial_until, plan: null };
  return { state: 'expired', until: lic?.expires_at ?? device.trial_until, plan: lic?.plan ?? null };
}

/** Signed status for the app; the app checks the signature with the built-in public key. */
export function signedStatus(db, signer, device) {
  const now = Date.now();
  const s = deviceState(db, device, now);
  const settings = getSettings(db);
  const payload = JSON.stringify({
    v: 1,
    device_id: device.device_id,
    state: s.state,
    until: s.until,
    plan: s.plan,
    server_time: now,
    // A message for this one device wins over the one for all apps.
    message: device.message || settings.app_message || null,
    inbox: db.prepare('SELECT COUNT(*) AS n FROM inbox WHERE device_id = ?').get(device.id).n,
    signed_auth: !!device.sign_key
  });
  return { payload, sig: signer.sign(payload) };
}

const KEEP_IPS = 20;

/** Last address of a device plus a short history (newest [KEEP_IPS]). */
export function rememberIp(db, deviceId, ip, now = Date.now()) {
  const value = String(ip).slice(0, 64);
  if (!isIP(value)) return;
  db.prepare('UPDATE devices SET last_ip = ? WHERE id = ?').run(value, deviceId);
  db.prepare(`INSERT INTO device_ips(device_id, ip, first_at, last_at) VALUES(?, ?, ?, ?)
      ON CONFLICT(device_id, ip) DO UPDATE SET last_at = excluded.last_at, hits = hits + 1`).run(deviceId, value, now, now);
  db.prepare(`DELETE FROM device_ips WHERE device_id = ? AND ip NOT IN
      (SELECT ip FROM device_ips WHERE device_id = ? ORDER BY last_at DESC LIMIT ?)`).run(deviceId, deviceId, KEEP_IPS);
}

/**
 * Called by the app on start and about once a day. Registers new devices
 * (and starts the trial), checks the device secret for known ones.
 */
export function hello(db, signer, body, signed = null, ip = null) {
  const model = String(body.model || '').slice(0, 80) || null;
  const version = String(body.app_version || '').slice(0, 30) || null;
  const android = String(body.android || '').slice(0, 20) || null;
  const now = Date.now();
  if (signed) {
    db.prepare('UPDATE devices SET model = ?, app_version = ?, android = IFNULL(?, android), last_seen = ? WHERE id = ?')
      .run(model, version, android, now, signed.id);
    if (ip) rememberIp(db, signed.id, ip, now);
    return finishHello(db, signer, body, db.prepare('SELECT * FROM devices WHERE id = ?').get(signed.id));
  }
  const deviceId = normaliseDeviceId(body.device_id);
  const secret = String(body.device_secret || '');
  if (!deviceId || secret.length < 32 || secret.length > 128) throw new HttpError(400, 'bad_device');
  let device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  if (!device) {
    const trialDays = Math.max(0, parseInt(getSettings(db).trial_days, 10) || 0);
    db.prepare(`INSERT INTO devices(device_id, secret_hash, model, app_version, android, first_seen, last_seen, trial_until)
                VALUES(?, ?, ?, ?, ?, ?, ?, ?)`)
      .run(deviceId, sha256(secret), model, version, android, now, now, now + trialDays * DAY);
    logEvent(db, 'device_new', `${deviceId} · ${model || '?'} · ${version || '?'}`);
    device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  } else {
    // After "reset_secret" in the admin panel the next app to report takes the id over.
    if (device.secret_hash === '') {
      db.prepare('UPDATE devices SET secret_hash = ? WHERE id = ?').run(sha256(secret), device.id);
      logEvent(db, 'device_reclaimed', deviceId);
    } else if (device.secret_hash !== sha256(secret)) {
      // Someone else using a known id: refuse without telling anything.
      throw new HttpError(403, 'device_mismatch');
    } else if (device.sign_key) {
      // This device signs its requests: the bare secret is no longer enough.
      throw new HttpError(401, 'signature_required');
    }
    db.prepare('UPDATE devices SET model = ?, app_version = ?, android = IFNULL(?, android), last_seen = ? WHERE id = ?')
      .run(model, version, android, now, device.id);
    device = db.prepare('SELECT * FROM devices WHERE id = ?').get(device.id);
  }
  if (ip) rememberIp(db, device.id, ip, now);
  // First signing key of this device (trust on first use, protected by the secret).
  const signKey = validSignKey(body.sign_key);
  if (signKey && !device.sign_key) {
    db.prepare('UPDATE devices SET sign_key = ? WHERE id = ?').run(signKey, device.id);
    device = db.prepare('SELECT * FROM devices WHERE id = ?').get(device.id);
  }
  return finishHello(db, signer, body, device);
}

function finishHello(db, signer, body, device) {
  // Device key (for the customer portal) and the app's public key for
  // end-to-end encrypted items – both made by the app, only hashes/public parts stored.
  const key = normaliseDeviceKey(body.device_key);
  if (key && device.key_hash !== sha256(key)) {
    db.prepare('UPDATE devices SET key_hash = ?, key_fails = 0, key_locked_until = 0 WHERE id = ?').run(sha256(key), device.id);
    db.prepare('DELETE FROM portal_sessions WHERE device_id = ?').run(device.id);
  }
  const encKey = String(body.enc_key || '');
  if (/^[A-Za-z0-9+/=]{80,200}$/.test(encKey) && device.enc_key !== encKey) {
    db.prepare('UPDATE devices SET enc_key = ? WHERE id = ?').run(encKey, device.id);
  }
  return signedStatus(db, signer, device);
}

/** Authenticates the app itself (device id + secret) for inbox calls. */
export function deviceBySecret(db, body, signed = null) {
  if (signed) return signed;
  const deviceId = normaliseDeviceId(body.device_id);
  const secret = String(body.device_secret || '');
  if (!deviceId || secret.length < 32) throw new HttpError(400, 'bad_device');
  const device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  if (!device || !device.secret_hash || device.secret_hash !== sha256(secret)) throw new HttpError(403, 'device_mismatch');
  if (device.sign_key) throw new HttpError(401, 'signature_required');
  return device;
}

/** Items waiting for this app (still encrypted). */
export function inboxFor(db, body, signed = null) {
  const device = deviceBySecret(db, body, signed);
  db.prepare('DELETE FROM inbox WHERE created_at < ?').run(Date.now() - DAY);
  return db.prepare('SELECT id, kind, label, blob, created_at FROM inbox WHERE device_id = ? ORDER BY id').all(device.id);
}

/** The app confirms what it imported; those rows are deleted. */
export function inboxAck(db, body, signed = null) {
  const device = deviceBySecret(db, body, signed);
  const ids = Array.isArray(body.ids) ? body.ids.map(Number).filter(Number.isInteger).slice(0, 100) : [];
  const del = db.prepare('DELETE FROM inbox WHERE id = ? AND device_id = ?');
  let n = 0;
  for (const id of ids) n += Number(del.run(id, device.id).changes);
  if (n) logEvent(db, 'inbox_delivered', `${device.device_id} · ${n}`);
  return { deleted: n };
}

/** Public status for the activation page (no secrets, no licence code). */
export function publicStatus(db, rawDeviceId) {
  const deviceId = normaliseDeviceId(rawDeviceId);
  if (!deviceId) throw new HttpError(400, 'bad_device');
  const device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
  if (!device) throw new HttpError(404, 'device_unknown');
  const s = deviceState(db, device);
  return { device_id: deviceId, state: s.state, until: s.until, plan: s.plan, model: device.model };
}

/**
 * Binds a licence code to a device. Unused codes start running now – or, when
 * the device still has running time from an earlier licence, after that.
 */
export function activate(db, body) {
  const deviceId = normaliseDeviceId(body.device_id);
  if (!deviceId) throw new HttpError(400, 'bad_device');
  const code = normaliseCode(body.code);
  if (!code) throw new HttpError(400, 'bad_code');
  const now = Date.now();

  db.exec('BEGIN IMMEDIATE');
  try {
    const device = db.prepare('SELECT * FROM devices WHERE device_id = ?').get(deviceId);
    if (!device) throw new HttpError(404, 'device_unknown');
    if (device.blocked) throw new HttpError(403, 'device_blocked');
    const lic = db.prepare('SELECT * FROM licenses WHERE code = ?').get(code);
    if (!lic) throw new HttpError(404, 'invalid_code');
    const state = licenseState(lic, now);
    if (state === 'revoked') throw new HttpError(403, 'invalid_code');
    if (state === 'expired') throw new HttpError(403, 'code_expired');

    if (device.license_id !== lic.id) {
      const used = db.prepare('SELECT COUNT(*) AS n FROM devices WHERE license_id = ?').get(lic.id).n;
      if (used >= lic.max_devices) throw new HttpError(409, 'code_in_use');
    }

    if (state === 'unused') {
      let start = now;
      const current = device.license_id && device.license_id !== lic.id
        ? db.prepare('SELECT * FROM licenses WHERE id = ?').get(device.license_id) : null;
      if (licenseState(current, now) === 'active' && current.expires_at) start = Math.max(now, current.expires_at);
      const days = lic.duration_days;
      db.prepare('UPDATE licenses SET activated_at = ?, expires_at = ? WHERE id = ?')
        .run(now, days == null ? null : start + days * DAY, lic.id);
    }
    db.prepare('UPDATE devices SET license_id = ? WHERE id = ?').run(lic.id, device.id);
    logEvent(db, 'activate', `${deviceId} ← ${code}`);
    db.exec('COMMIT');
  } catch (e) {
    db.exec('ROLLBACK');
    throw e;
  }
  return publicStatus(db, deviceId);
}
