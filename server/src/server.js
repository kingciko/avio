// AVIO server: activation page, app API and admin panel in one small process.
// No third-party packages – only Node.js 22 built-ins.
import { createServer } from 'node:http';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { openDb } from './db.js';
import { loadSigningKey } from './crypto.js';
import { HttpError, send, readJson, readRaw, parseCookies, clientIp, isHttps, RateLimiter, sendStatic } from './http.js';
import { hello, publicStatus, activate, inboxFor, inboxAck, signedDevice, deviceBySecret, deviceState } from './licensing.js';
import { createMeta } from './meta.js';
import { createEspn } from './espn.js';
import { createGeo } from './geo.js';
import { gunzipSync } from 'node:zlib';
import * as portal from './portal.js';
import * as shop from './shop.js';
import * as admin from './admin.js';
import { addReport, listReports, deleteReports } from './reports.js';
import { getSettings } from './db.js';

const ROOT = dirname(dirname(fileURLToPath(import.meta.url)));
const PUBLIC = join(ROOT, 'public');

export function createApp(options = {}) {
  const dataDir = options.dataDir || process.env.DATA_DIR || join(ROOT, 'data');
  const trustProxy = (options.trustProxy ?? process.env.TRUST_PROXY ?? '1') !== '0';
  const publicOrigin = options.publicOrigin ?? process.env.PUBLIC_ORIGIN ?? '';   // e.g. https://avio.cko.pp.ua
  const db = openDb(dataDir);
  const signer = loadSigningKey(dataDir);
  const generated = admin.ensureAdmin(db, process.env.ADMIN_USER, process.env.ADMIN_PASSWORD);
  if (generated) {
    console.log('==================================================================');
    console.log(` Erster Admin angelegt: Benutzer "${process.env.ADMIN_USER || 'admin'}", Passwort: ${generated}`);
    console.log(' Bitte nach dem ersten Login unter "Konto" ändern.');
    console.log('==================================================================');
  }

  const limits = {
    hello: new RateLimiter(60, 60_000),
    activate: new RateLimiter(12, 10 * 60_000),
    status: new RateLimiter(60, 60_000),
    login: new RateLimiter(8, 15 * 60_000),
    portalLogin: new RateLimiter(10, 15 * 60_000),
    portal: new RateLimiter(120, 60_000),
    inbox: new RateLimiter(60, 60_000),
    checkout: new RateLimiter(20, 10 * 60_000),
    admin: new RateLimiter(600, 60_000),
    meta: new RateLimiter(600, 60_000)
  };

  // Sports fixtures, TMDB proxy and extra EPG for licensed apps.
  const meta = createMeta(db, dataDir, { fetch: options.fetch, config: options.metaConfig, sportsDbDelay: options.sportsDbDelay });
  const espn = createEspn({ fetchImpl: options.fetch || globalThis.fetch });
  if (options.metaTimers !== false) meta.start();
  // Place and internet provider of device addresses (DB-IP lite, refreshed monthly). GEOIP=0 turns it off.
  const geo = options.geo || createGeo({
    dir: join(dataDir, 'geo'), enabled: process.env.GEOIP !== '0', fetchImpl: options.fetch,
    log: (m) => console.log(m)
  });
  let geoTimer = null;
  if (options.metaTimers !== false) {
    geo.refresh()?.catch(() => {});
    geoTimer = setInterval(() => geo.refresh()?.catch(() => {}), 86_400_000);
    geoTimer.unref();
  }
  // Remove unfinished shop orders (hourly).
  const orderTimer = setInterval(() => { try { shop.cleanupOrders(db); } catch (e) { console.error(e); } }, 3_600_000);
  orderTimer.unref();

  function requireAdmin(req) {
    const a = admin.sessionAdmin(db, parseCookies(req)[admin.SESSION_COOKIE]);
    if (!a) throw new HttpError(401, 'login_required');
    return a;
  }

  // Admin writes must come from our own pages (CSRF protection on top of SameSite=Strict).
  function checkOrigin(req) {
    if (req.method === 'GET') return;
    const origin = req.headers.origin;
    const host = req.headers['x-forwarded-host'] || req.headers.host;
    const ok = !origin || origin === publicOrigin || origin === `https://${host}` || origin === `http://${host}`;
    if (!ok || req.headers['x-avio'] !== '1') throw new HttpError(403, 'bad_origin');
  }

  function cookie(req, value, maxAge, name = admin.SESSION_COOKIE) {
    // Secure only over https (via Cloudflare/nginx); direct calls in the home
    // network (http://192.168.x.x:8090) would otherwise lose the cookie.
    const secure = isHttps(req, trustProxy) ? '; Secure' : '';
    // The portal cookie must survive the redirect back from the payment page
    // (a cross-site navigation), so it is "Lax"; writes are still protected by
    // the X-Avio header + origin check.
    const sameSite = name === portal.PORTAL_COOKIE ? 'Lax' : 'Strict';
    return `${name}=${value}; Path=/; HttpOnly; SameSite=${sameSite}; Max-Age=${maxAge}${secure}`;
  }

  async function route(req, res) {
    const url = new URL(req.url, 'http://local');
    const path = url.pathname.replace(/\/+$/, '') || '/';
    const ip = clientIp(req, trustProxy);
    const m = req.method;

    // ---------- pages
    if (m === 'GET' || m === 'HEAD') {
      if (path === '/') return sendStatic(res, PUBLIC, 'index.html');
      if (path === '/aktivieren' || path === '/activate') return sendStatic(res, PUBLIC, 'aktivieren.html');
      if (path === '/admin') return sendStatic(res, PUBLIC, 'admin.html');
      if (path === '/portal' || path === '/kunden') return sendStatic(res, PUBLIC, 'portal.html');
      if (path.startsWith('/assets/')) return sendStatic(res, PUBLIC, path.slice(1));
      if (path === '/healthz') return send(res, 200, { ok: true });
    }

    // ---------- app API
    // App calls: signed (new apps) or with the device secret (first contact / old apps).
    if ((path === '/api/v1/device/hello' || path === '/api/v1/device/inbox' || path === '/api/v1/device/inbox/ack'
        || path === '/api/v1/device/report') && m === 'POST') {
      (path === '/api/v1/device/hello' ? limits.hello : limits.inbox).check(ip);
      const raw = await readRaw(req, 32 * 1024);
      let body = {};
      if (raw.length) {
        try { body = JSON.parse(raw.toString('utf8')); } catch { throw new HttpError(400, 'bad_json'); }
        if (!body || typeof body !== 'object' || Array.isArray(body)) throw new HttpError(400, 'bad_json');
      }
      const signed = signedDevice(db, req, raw, path);
      if (path === '/api/v1/device/hello') return send(res, 200, hello(db, signer, body, signed, ip));
      if (path === '/api/v1/device/inbox') return send(res, 200, inboxFor(db, body, signed));
      if (path === '/api/v1/device/report') return send(res, 200, addReport(db, body, signed));
      return send(res, 200, inboxAck(db, body, signed));
    }
    // Data for the app: only for devices with a running trial or licence.
    if (path.startsWith('/api/v1/meta/') && m === 'POST') {
      limits.meta.check(ip);
      const raw = await readRaw(req, 8 * 1024);
      let body = {};
      if (raw.length) {
        try { body = JSON.parse(raw.toString('utf8')); } catch { throw new HttpError(400, 'bad_json'); }
        if (!body || typeof body !== 'object' || Array.isArray(body)) throw new HttpError(400, 'bad_json');
      }
      const device = deviceBySecret(db, body, signedDevice(db, req, raw, path));
      const st = deviceState(db, device).state;
      if (st !== 'active' && st !== 'trial') throw new HttpError(402, 'license_required');
      if (path === '/api/v1/meta/sports') {
        const data = meta.sports();
        if (!data.fixtures.length) meta.refreshSports().catch(() => {});
        return send(res, 200, data);
      }
      if (path === '/api/v1/meta/tmdb') {
        const params = body.params && typeof body.params === 'object' ? body.params : {};
        return send(res, 200, await meta.tmdb(body.path, params), { 'Content-Type': 'application/json; charset=utf-8' });
      }
      // Sports hub (ESPN, cached and cut down on the server).
      if (path.startsWith('/api/v1/meta/hub/')) {
        const what = path.slice('/api/v1/meta/hub/'.length);
        try {
          if (what === 'leagues') return send(res, 200, espn.leagues());
          if (what === 'day') return send(res, 200, await espn.day(body.date, body.leagues));
          if (what === 'game') return send(res, 200, await espn.game(body.league, body.id));
          if (what === 'standings') return send(res, 200, await espn.standings(body.league));
          if (what === 'teams') return send(res, 200, await espn.teams(body.league));
        } catch (err) {
          if (err.status === 400) throw new HttpError(400, err.message);
          throw new HttpError(502, 'source_unavailable');
        }
        throw new HttpError(404, 'not_found');
      }
      if (path === '/api/v1/meta/epg') {
        const { body: gz, etag } = await meta.epg(body.country);
        if (req.headers['if-none-match'] === etag) return send(res, 304, '', { ETag: etag });
        const gzipOk = /\bgzip\b/.test(String(req.headers['accept-encoding'] || ''));
        return send(res, 200, gzipOk ? gz : gunzipSync(gz), {
          'Content-Type': 'application/json; charset=utf-8', ETag: etag, ...(gzipOk ? { 'Content-Encoding': 'gzip' } : {})
        });
      }
      throw new HttpError(404, 'not_found');
    }
    if (path === '/api/v1/stripe/webhook' && m === 'POST') {
      return send(res, 200, shop.webhook(db, await readRaw(req), req.headers['stripe-signature']));
    }
    if (path === '/api/v1/public-key' && m === 'GET') {
      return send(res, 200, { alg: 'ecdsa-p256-sha256', key: signer.publicKeyRaw });
    }

    // ---------- activation page API
    if (path === '/api/v1/info' && m === 'GET') {
      const s = getSettings(db);
      return send(res, 200, { shop_url: s.shop_url || null, contact: s.contact || null, trial_days: Number(s.trial_days),
        shop: shop.offers(db) });
    }
    if (path === '/api/v1/status' && m === 'GET') {
      limits.status.check(ip);
      return send(res, 200, publicStatus(db, url.searchParams.get('device')));
    }
    if (path === '/api/v1/activate' && m === 'POST') {
      limits.activate.check(ip);
      return send(res, 200, activate(db, await readJson(req)));
    }

    // ---------- customer portal API
    if (path.startsWith('/api/portal/')) {
      limits.portal.check(ip);
      checkOrigin(req);
      const sub = path.slice('/api/portal/'.length);
      const token = parseCookies(req)[portal.PORTAL_COOKIE];
      if (sub === 'login' && m === 'POST') {
        limits.portalLogin.check(ip);
        const r = portal.portalLogin(db, await readJson(req));
        return send(res, 200, { ok: true }, { 'Set-Cookie': cookie(req, r.token, r.maxAge, portal.PORTAL_COOKIE) });
      }
      if (sub === 'logout' && m === 'POST') {
        portal.portalLogout(db, token);
        return send(res, 200, { ok: true }, { 'Set-Cookie': cookie(req, '', 0, portal.PORTAL_COOKIE) });
      }
      const device = portal.portalDevice(db, token);
      if (sub === 'me' && m === 'GET') return send(res, 200, portal.portalMe(db, device));
      if (sub === 'activate' && m === 'POST') {
        limits.activate.check(ip);
        portal.portalActivate(db, device, await readJson(req));
        return send(res, 200, portal.portalMe(db, db.prepare('SELECT * FROM devices WHERE id = ?').get(device.id)));
      }
      if (sub === 'inbox' && m === 'POST') return send(res, 200, portal.portalSend(db, device, await readJson(req)));
      if (sub === 'shop' && m === 'GET') return send(res, 200, shop.offers(db));
      if (sub === 'checkout' && m === 'POST') {
        limits.checkout.check(ip);
        const origin = publicOrigin || `https://${req.headers['x-forwarded-host'] || req.headers.host}`;
        return send(res, 200, await shop.checkout(db, device, await readJson(req), origin));
      }
      if (sub === 'order' && m === 'GET') return send(res, 200, shop.orderStatus(db, device, url.searchParams.get('session')));
      const match = sub.match(/^inbox\/(\d+)$/);
      if (match && m === 'DELETE') return send(res, 200, portal.portalDelete(db, device, Number(match[1])));
    }

    // ---------- admin API
    if (path.startsWith('/api/admin/')) {
      limits.admin.check(ip);
      checkOrigin(req);
      const sub = path.slice('/api/admin/'.length);

      if (sub === 'login' && m === 'POST') {
        limits.login.check(ip);
        const r = admin.login(db, await readJson(req));
        limits.login.reset(ip);
        return send(res, 200, { username: r.username }, { 'Set-Cookie': cookie(req, r.token, r.maxAge) });
      }
      if (sub === 'logout' && m === 'POST') {
        admin.logout(db, parseCookies(req)[admin.SESSION_COOKIE]);
        return send(res, 200, { ok: true }, { 'Set-Cookie': cookie(req, '', 0) });
      }
      const who = requireAdmin(req);
      if (sub === 'me' && m === 'GET') return send(res, 200, who);
      if (sub === 'password' && m === 'POST') {
        admin.changePassword(db, who, await readJson(req));
        return send(res, 200, { ok: true }, { 'Set-Cookie': cookie(req, '', 0) });
      }
      if (sub === 'stats' && m === 'GET') return send(res, 200, admin.stats(db));
      if (sub === 'licenses' && m === 'GET') return send(res, 200, admin.listLicenses(db, Object.fromEntries(url.searchParams)));
      if (sub === 'licenses' && m === 'POST') return send(res, 200, { codes: admin.createLicenses(db, await readJson(req)) });
      if (sub === 'licenses.csv' && m === 'GET') {
        return send(res, 200, admin.licensesCsv(db), {
          'Content-Type': 'text/csv; charset=utf-8',
          'Content-Disposition': `attachment; filename="avio-lizenzen-${new Date().toISOString().slice(0, 10)}.csv"`
        });
      }
      let match = sub.match(/^licenses\/(\d+)$/);
      if (match && m === 'PATCH') return send(res, 200, admin.updateLicense(db, Number(match[1]), await readJson(req)));
      if (match && m === 'DELETE') { admin.deleteLicense(db, Number(match[1])); return send(res, 200, { ok: true }); }
      if (sub === 'devices' && m === 'GET') return send(res, 200, admin.listDevices(db, Object.fromEntries(url.searchParams), geo));
      match = sub.match(/^devices\/(\d+)\/ips$/);
      if (match && m === 'GET') return send(res, 200, admin.deviceIps(db, Number(match[1]), geo));
      match = sub.match(/^devices\/(\d+)$/);
      if (match && m === 'PATCH') return send(res, 200, admin.updateDevice(db, Number(match[1]), await readJson(req)) || { ok: true });
      if (match && m === 'DELETE') { admin.deleteDevice(db, Number(match[1])); return send(res, 200, { ok: true }); }
      if (sub === 'settings' && m === 'GET') return send(res, 200, admin.readSettings(db, signer.publicKeyRaw));
      if (sub === 'settings' && m === 'PUT') { admin.writeSettings(db, await readJson(req)); return send(res, 200, { ok: true }); }
      if (sub === 'orders' && m === 'GET') return send(res, 200, shop.listOrders(db, Object.fromEntries(url.searchParams)));
      if (sub === 'reports' && m === 'GET') return send(res, 200, listReports(db, Object.fromEntries(url.searchParams)));
      if (sub === 'reports' && m === 'DELETE') return send(res, 200, deleteReports(db));
      match = sub.match(/^reports\/(\d+)$/);
      if (match && m === 'DELETE') return send(res, 200, deleteReports(db, Number(match[1])));
      if (sub === 'events' && m === 'GET') return send(res, 200, admin.events(db, Number(url.searchParams.get('limit'))));
      if (sub === 'meta' && m === 'GET') return send(res, 200, { ...meta.status(), geo: geo.status() });
      if (sub === 'sports' && m === 'GET') return send(res, 200, { ...meta.sports({ all: true }), status: meta.status() });
      if (sub === 'meta/refresh' && m === 'POST') { meta.refreshSports().catch(() => {}); return send(res, 200, { ok: true }); }
    }

    throw new HttpError(404, 'not_found');
  }

  const server = createServer(async (req, res) => {
    try {
      await route(req, res);
    } catch (e) {
      if (e instanceof HttpError) {
        const headers = e.status === 429 ? { 'Retry-After': e.message } : {};
        if (!res.headersSent) send(res, e.status, { error: e.code }, headers);
      } else {
        console.error(new Date().toISOString(), req.method, req.url, e);
        if (!res.headersSent) send(res, 500, { error: 'server_error' });
      }
    }
  });
  server.on('close', () => { meta.stop(); clearInterval(orderTimer); if (geoTimer) clearInterval(geoTimer); geo.close?.(); });
  return { server, db, signer, limits, meta };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const port = Number(process.env.PORT || 8090);
  const host = process.env.HOST || '0.0.0.0';
  const { server } = createApp();
  server.listen(port, host, () => console.log(`AVIO-Server läuft auf http://${host}:${port}`));
  const stop = () => server.close(() => process.exit(0));
  process.on('SIGTERM', stop);
  process.on('SIGINT', stop);
}
