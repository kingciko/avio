// End-to-end tests against a real server on a random port with a temp database.
import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createPublicKey, verify } from 'node:crypto';

process.env.ADMIN_USER = 'admin';
process.env.ADMIN_PASSWORD = 'test-password-123';
const { createApp } = await import('../src/server.js');
const { metaConfig } = await import('../src/meta.js');
const { gzipSync } = await import('node:zlib');

// Upstream services (API-Sports, TheSportsDB, TMDB, epgshare01) are faked.
const upstream = { calls: [] };
function xmltvNow(offsetMin) {
  const d = new Date(Date.now() + offsetMin * 60_000);
  const p = (n) => String(n).padStart(2, '0');
  return `${d.getUTCFullYear()}${p(d.getUTCMonth() + 1)}${p(d.getUTCDate())}${p(d.getUTCHours())}${p(d.getUTCMinutes())}00 +0000`;
}
async function fakeFetch(url, init) {
  const u = String(url);
  const json = (v, headers = {}) => new Response(JSON.stringify(v), { status: 200, headers: { 'content-type': 'application/json', ...headers } });
  if (u.includes('api-sports.io')) {
    upstream.calls.push(u);
    assert.equal(init.headers['x-apisports-key'], 'test');
    return json({ errors: [], response: [
      { fixture: { id: 1, date: new Date(Date.now() + 3_600_000).toISOString(), status: { short: 'NS', elapsed: null } },
        league: { name: 'Bundesliga', country: 'Germany', logo: 'https://media.api-sports.io/l/78.png' },
        teams: { home: { name: 'Bayern München', logo: 'h.png' }, away: { name: 'Borussia Dortmund', logo: 'a.png' } },
        goals: { home: null, away: null } },
      { fixture: { id: 2, date: new Date(Date.now() + 3_600_000).toISOString(), status: { short: 'NS' } },
        league: { name: 'Primera B', country: 'Chile' }, teams: { home: { name: 'X' }, away: { name: 'Y' } }, goals: {} }
    ] }, { 'x-ratelimit-requests-remaining': '98' });
  }
  if (u.includes('thesportsdb.com')) {
    upstream.calls.push(u);
    const sport = new URL(u).searchParams.get('s');
    if (sport !== 'Darts') return json({ events: null });
    return json({ events: [{ idEvent: '77', strSport: 'Darts', strEvent: 'PDC World Championship', strLeague: 'PDC',
      strTimestamp: new Date(Date.now() + 7_200_000).toISOString().slice(0, 19) }] });
  }
  if (u.startsWith('https://api.themoviedb.org/')) {
    upstream.calls.push(u);
    return json({ results: [{ id: 603, title: 'The Matrix' }] });
  }
  if (u.includes('epgshare01.online')) {
    upstream.calls.push(u);
    if (u.includes('SI1')) return new Response('not found', { status: 404 });
    const xml = `<?xml version="1.0"?><tv><channel id="Sky.Sport.Bundesliga.de"><display-name>Sky Sport Bundesliga</display-name><icon src="https://x/logo.png"/></channel>
<channel id="Empty.de"><display-name>Empty</display-name></channel>
<programme start="${xmltvNow(-30)}" stop="${xmltvNow(90)}" channel="Sky.Sport.Bundesliga.de"><title lang="de">Bayern &amp; Dortmund</title><desc>Live</desc></programme>
<programme start="${xmltvNow(-6000)}" stop="${xmltvNow(-5900)}" channel="Sky.Sport.Bundesliga.de"><title>Old</title></programme></tv>`;
    return new Response(gzipSync(xml), { status: 200 });
  }
  return realFetch(url, init);
}
const realFetch = globalThis.fetch;

let base, app, dir, cookie = '';
const SECRET = 'x'.repeat(40);

async function call(method, path, body, headers = {}) {
  const res = await fetch(base + path, {
    method,
    headers: { ...(body ? { 'Content-Type': 'application/json' } : {}), ...headers },
    body: body ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let json; try { json = JSON.parse(text); } catch { json = text; }
  return { status: res.status, body: json, headers: res.headers };
}
const adminCall = (method, path, body) => call(method, '/api/admin/' + path, body, { 'X-Avio': '1', Cookie: cookie });

before(async () => {
  dir = mkdtempSync(join(tmpdir(), 'avio-test-'));
  app = createApp({ dataDir: dir, trustProxy: '0', publicOrigin: '', metaTimers: false, fetch: fakeFetch, sportsDbDelay: 0,
    metaConfig: { ...metaConfig({}), apiSportsKey: 'test', tmdbKey: 'tmdbkey', apiSportsSports: ['football'], countries: ['Germany'] },
    geo: { lookup: (ip) => ({ isp: 'Test-Provider', city: 'Teststadt', country: 'Deutschland', country_code: 'DE', ip }), status: () => ({}), refresh: () => null } });
  await new Promise((r) => app.server.listen(0, '127.0.0.1', r));
  base = `http://127.0.0.1:${app.server.address().port}`;
});
after(() => { app.server.close(); rmSync(dir, { recursive: true, force: true }); });

test('pages are served with security headers', async () => {
  for (const p of ['/', '/aktivieren', '/admin', '/assets/style.css']) {
    const r = await call('GET', p);
    assert.equal(r.status, 200, p);
    assert.match(r.headers.get('content-security-policy'), /default-src 'self'/);
  }
});

test('new device gets a signed trial status', async () => {
  const r = await call('POST', '/api/v1/device/hello', { device_id: 'K7Q2-9XFA-3MDP', device_secret: SECRET, model: 'Test TV', app_version: '0.0.47' });
  assert.equal(r.status, 200);
  const payload = JSON.parse(r.body.payload);
  assert.equal(payload.state, 'trial');
  const key = (await call('GET', '/api/v1/public-key')).body.key;
  const pub = createPublicKey({ key: Buffer.from(key, 'base64'), format: 'der', type: 'spki' });
  assert.ok(verify('sha256', Buffer.from(r.body.payload), pub, Buffer.from(r.body.sig, 'base64')));
});

test('a different secret for a known device is refused', async () => {
  const r = await call('POST', '/api/v1/device/hello', { device_id: 'K7Q2-9XFA-3MDP', device_secret: 'y'.repeat(40) });
  assert.equal(r.status, 403);
});

test('admin login, create licence, activate, extend', async () => {
  assert.equal((await adminCall('GET', 'stats')).status, 401);
  const noHeader = await call('POST', '/api/admin/login', { username: 'admin', password: 'test-password-123' });
  assert.equal(noHeader.status, 403);
  assert.equal((await adminCall('POST', 'login', { username: 'admin', password: 'wrong' })).status, 401);
  const login = await adminCall('POST', 'login', { username: 'admin', password: 'test-password-123' });
  assert.equal(login.status, 200);
  cookie = login.headers.get('set-cookie').split(';')[0];
  assert.match(login.headers.get('set-cookie'), /HttpOnly; SameSite=Strict/);

  const created = await adminCall('POST', 'licenses', { plan: 'month', count: 2, max_devices: 1, customer: 'Test' });
  assert.equal(created.body.codes.length, 2);
  const [code, code2] = created.body.codes;
  assert.match(code, /^AVIO-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);

  assert.equal((await call('POST', '/api/v1/activate', { device_id: 'ZZZZ-ZZZZ-ZZZZ', code })).body.error, 'device_unknown');
  assert.equal((await call('POST', '/api/v1/activate', { device_id: 'K7Q2-9XFA-3MDP', code: 'AVIO-AAAA-BBBB-CCCC' })).body.error, 'invalid_code');

  const act = await call('POST', '/api/v1/activate', { device_id: 'k7q29xfa3mdp', code: code.toLowerCase().replace(/-/g, ' ') });
  assert.equal(act.status, 200);
  assert.equal(act.body.state, 'active');
  const days = Math.round((act.body.until - Date.now()) / 86400000);
  assert.equal(days, 30);

  // Second device may not use a single-device code.
  await call('POST', '/api/v1/device/hello', { device_id: 'AAAA-BBBB-CCCC', device_secret: SECRET });
  assert.equal((await call('POST', '/api/v1/activate', { device_id: 'AAAA-BBBB-CCCC', code })).body.error, 'code_in_use');

  // A second month on the same device starts after the first one.
  const renew = await call('POST', '/api/v1/activate', { device_id: 'K7Q2-9XFA-3MDP', code: code2 });
  assert.equal(Math.round((renew.body.until - Date.now()) / 86400000), 60);

  const hello = await call('POST', '/api/v1/device/hello', { device_id: 'K7Q2-9XFA-3MDP', device_secret: SECRET });
  assert.equal(JSON.parse(hello.body.payload).state, 'active');

  const list = await adminCall('GET', 'licenses?q=Test');
  assert.equal(list.body.length, 2);
  const lic = list.body.find((l) => l.code === code2);
  const ext = await adminCall('PATCH', 'licenses/' + lic.id, { action: 'extend', days: 10 });
  assert.equal(Math.round((ext.body.expires_at - Date.now()) / 86400000), 70);

  await adminCall('PATCH', 'licenses/' + lic.id, { action: 'revoke' });
  const after = await call('POST', '/api/v1/device/hello', { device_id: 'K7Q2-9XFA-3MDP', device_secret: SECRET });
  assert.equal(JSON.parse(after.body.payload).state, 'trial');

  const devices = await adminCall('GET', 'devices');
  assert.equal(devices.body.length, 2);
  assert.ok(!('secret_hash' in devices.body[0]));
  const csv = await adminCall('GET', 'licenses.csv');
  assert.match(csv.body, /Code;Plan/);
});

test('admin sees the last IP with provider and the IP history of a device', async () => {
  await call('POST', '/api/v1/device/hello', { device_id: 'K7Q2-9XFA-3MDP', device_secret: SECRET });
  const list = await adminCall('GET', 'devices?q=K7Q2');
  const dev = list.body.find((d) => d.device_id === 'K7Q2-9XFA-3MDP');
  assert.equal(dev.last_ip, '127.0.0.1');
  assert.equal(dev.geo.isp, 'Test-Provider');
  const ips = await adminCall('GET', `devices/${dev.id}/ips`);
  assert.equal(ips.status, 200);
  assert.equal(ips.body[0].ip, '127.0.0.1');
  assert.ok(ips.body[0].hits >= 2);
  assert.equal(ips.body[0].geo.city, 'Teststadt');
});

test('error reports: stored without URLs, counted up, listed and deleted; stats and device message', async () => {
  const id = 'R3PT-9XFA-3MDP';
  await call('POST', '/api/v1/device/hello', { device_id: id, device_secret: SECRET, model: 'Old Box', app_version: '0.0.110', android: '24' });
  const report = { device_id: id, device_secret: SECRET, kind: 'playback', app_version: '0.0.110', android: '24',
    title: 'Source error 2004 at http://iptv.example:8080/live/user/pass/1.ts', detail: 'stack… https://x.y/z?password=geheim' };
  assert.equal((await call('POST', '/api/v1/device/report', report)).status, 200);
  assert.equal((await call('POST', '/api/v1/device/report', report)).status, 200);
  assert.equal((await call('POST', '/api/v1/device/report', { ...report, kind: 'nope' })).status, 400);
  assert.equal((await call('POST', '/api/v1/device/report', { ...report, device_secret: 'z'.repeat(40) })).status, 403);
  const list = await adminCall('GET', 'reports?q=R3PT');
  assert.equal(list.status, 200);
  assert.equal(list.body.length, 1);
  assert.equal(list.body[0].count, 2);
  assert.equal(list.body[0].title, 'Source error 2004 at <url>');
  assert.doesNotMatch(list.body[0].detail, /geheim|x\.y/);
  assert.equal(list.body[0].android, '24');

  const stats = await adminCall('GET', 'stats');
  assert.ok(stats.body.versions.some((v) => v.name === '0.0.110'));
  assert.ok(stats.body.android.some((v) => v.name === '24'));
  assert.ok(stats.body.reports >= 1);

  const dev = (await adminCall('GET', 'devices?q=R3PT')).body[0];
  assert.equal(dev.android, '24');
  assert.equal((await adminCall('PATCH', 'devices/' + dev.id, { action: 'message', message: 'Nur für dich' })).status, 200);
  const hello = await call('POST', '/api/v1/device/hello', { device_id: id, device_secret: SECRET });
  assert.equal(JSON.parse(hello.body.payload).message, 'Nur für dich');

  assert.equal((await adminCall('DELETE', 'reports/' + list.body[0].id)).status, 200);
  assert.equal((await adminCall('GET', 'reports?q=R3PT')).body.length, 0);
});

test('activation is rate limited', async () => {
  let last;
  for (let i = 0; i < 14; i++) last = await call('POST', '/api/v1/activate', { device_id: 'K7Q2-9XFA-3MDP', code: 'AVIO-AAAA-BBBB-CCCC' });
  assert.equal(last.status, 429);
});

test('login cookie over plain http has no Secure flag', async () => {
  const plain = await call('POST', '/api/admin/login', { username: 'admin', password: 'test-password-123' }, { 'X-Avio': '1' });
  assert.equal(plain.status, 200);
  assert.doesNotMatch(plain.headers.get('set-cookie'), /Secure/);
});

test('customer portal: device key login, encrypted inbox, pickup deletes', async () => {
  const { generateKeyPairSync, webcrypto } = await import('node:crypto');
  const deviceKeys = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const encKey = deviceKeys.publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
  const SECRET2 = 'z'.repeat(40);
  const hello = await call('POST', '/api/v1/device/hello', { device_id: 'PQRS-TUVW-XYZ2', device_secret: SECRET2,
    device_key: 'KKKK-2222-MMMM', enc_key: encKey });
  assert.equal(hello.status, 200);

  const portalCall = (method, path, body, cookieHeader) =>
    call(method, '/api/portal/' + path, body, { 'X-Avio': '1', ...(cookieHeader ? { Cookie: cookieHeader } : {}) });
  assert.equal((await portalCall('POST', 'login', { device_id: 'PQRS-TUVW-XYZ2', device_key: 'KKKK-2222-MMMN' })).status, 401);
  const login = await portalCall('POST', 'login', { device_id: 'pqrs tuvw xyz2', device_key: 'kkkk2222mmmm' });
  assert.equal(login.status, 200);
  const c = login.headers.get('set-cookie').split(';')[0];
  const me = (await portalCall('GET', 'me', null, c)).body;
  assert.equal(me.enc_key, encKey);
  assert.equal(me.state, 'trial');

  // Browser side (same steps as portal.js) with WebCrypto.
  const subtle = webcrypto.subtle;
  const pub = await subtle.importKey('spki', Buffer.from(me.enc_key, 'base64'), { name: 'ECDH', namedCurve: 'P-256' }, false, []);
  const eph = await subtle.generateKey({ name: 'ECDH', namedCurve: 'P-256' }, true, ['deriveBits']);
  const bits = await subtle.deriveBits({ name: 'ECDH', public: pub }, eph.privateKey, 256);
  const hk = await subtle.importKey('raw', bits, 'HKDF', false, ['deriveKey']);
  const aes = await subtle.deriveKey({ name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(0), info: new TextEncoder().encode('avio-inbox-v1') },
    hk, { name: 'AES-GCM', length: 256 }, false, ['encrypt']);
  const iv = webcrypto.getRandomValues(new Uint8Array(12));
  const secretData = { type: 'm3u', name: 'Test', url: 'http://example.org/list.m3u', epg: '' };
  const ct = await subtle.encrypt({ name: 'AES-GCM', iv }, aes, new TextEncoder().encode(JSON.stringify(secretData)));
  const blob = { epk: Buffer.from(await subtle.exportKey('spki', eph.publicKey)).toString('base64'),
    iv: Buffer.from(iv).toString('base64'), ct: Buffer.from(ct).toString('base64') };
  assert.equal((await portalCall('POST', 'inbox', { kind: 'playlist', label: 'Playlist: Test', blob: 'plain' }, c)).status, 400);
  const sent = await portalCall('POST', 'inbox', { kind: 'playlist', label: 'Playlist: Test', blob }, c);
  assert.equal(sent.body.pending.length, 1);

  // The stored row must not contain the plain URL.
  const raw = app.db.prepare('SELECT blob FROM inbox').all().map((r) => r.blob).join('');
  assert.ok(!raw.includes('example.org'));

  // App side: fetch, decrypt (ECDH + HKDF + AES-GCM like the Kotlin code), acknowledge.
  const items = (await call('POST', '/api/v1/device/inbox', { device_id: 'PQRS-TUVW-XYZ2', device_secret: SECRET2 })).body;
  assert.equal(items.length, 1);
  assert.equal((await call('POST', '/api/v1/device/inbox', { device_id: 'PQRS-TUVW-XYZ2', device_secret: 'w'.repeat(40) })).status, 403);
  const env = JSON.parse(items[0].blob);
  const { createPublicKey, diffieHellman, hkdfSync, createDecipheriv } = await import('node:crypto');
  const shared = diffieHellman({ privateKey: deviceKeys.privateKey,
    publicKey: createPublicKey({ key: Buffer.from(env.epk, 'base64'), format: 'der', type: 'spki' }) });
  const key = Buffer.from(hkdfSync('sha256', shared, Buffer.alloc(0), Buffer.from('avio-inbox-v1'), 32));
  const data = Buffer.from(env.ct, 'base64');
  const decipher = createDecipheriv('aes-256-gcm', key, Buffer.from(env.iv, 'base64'));
  decipher.setAuthTag(data.subarray(data.length - 16));
  const plain = Buffer.concat([decipher.update(data.subarray(0, data.length - 16)), decipher.final()]).toString();
  assert.deepEqual(JSON.parse(plain), secretData);

  await call('POST', '/api/v1/device/inbox/ack', { device_id: 'PQRS-TUVW-XYZ2', device_secret: SECRET2, ids: [items[0].id] });
  assert.equal((await portalCall('GET', 'me', null, c)).body.pending.length, 0);

  // Wrong keys lock the portal after 10 tries.
  let last;
  for (let i = 0; i < 11; i++) last = await portalCall('POST', 'login', { device_id: 'PQRS-TUVW-XYZ2', device_key: 'AAAA-AAAA-AAAA' });
  assert.equal(last.status, 429);
});

test('shop: checkout via (mocked) Stripe, signed webhook activates the licence once', async () => {
  const { createHmac } = await import('node:crypto');
  process.env.STRIPE_SECRET_KEY = 'sk_test_dummy';
  process.env.STRIPE_WEBHOOK_SECRET = 'whsec_test';
  const realFetch = globalThis.fetch;
  let stripeParams = null;
  globalThis.fetch = async (url, init) => {
    if (String(url).startsWith('https://api.stripe.com/')) {
      stripeParams = new URLSearchParams(init.body);
      return new Response(JSON.stringify({ id: 'cs_test_123', url: 'https://checkout.stripe.com/c/pay/cs_test_123' }), { status: 200 });
    }
    return realFetch(url, init);
  };
  try {
    // Admin sets prices.
    const set = await adminCall('PUT', 'settings', { price_year: '14,99', currency: 'EUR' });
    assert.equal(set.status, 200);
    // Customer in the portal (device from the portal test, which hit the login limits on purpose).
    app.limits.portalLogin.hits.clear();
    const login = await call('POST', '/api/portal/login', { device_id: 'PQRS-TUVW-XYZ2', device_key: 'KKKK-2222-MMMM' }, { 'X-Avio': '1' });
    // The portal test locked this device on purpose; unlock for this test.
    if (login.status !== 200) {
      app.db.prepare("UPDATE devices SET key_locked_until = 0, key_fails = 0 WHERE device_id = 'PQRS-TUVW-XYZ2'").run();
    }
    const login2 = login.status === 200 ? login
      : await call('POST', '/api/portal/login', { device_id: 'PQRS-TUVW-XYZ2', device_key: 'KKKK-2222-MMMM' }, { 'X-Avio': '1' });
    const c = login2.headers.get('set-cookie').split(';')[0];
    assert.match(login2.headers.get('set-cookie'), /SameSite=Lax/);
    const p = (method, path, body) => call(method, '/api/portal/' + path, body, { 'X-Avio': '1', Cookie: c });

    const offers = (await p('GET', 'shop')).body;
    assert.equal(offers.enabled, true);
    assert.deepEqual(offers.plans.map((x) => [x.plan, x.amount]), [['year', 1499]]);
    assert.equal((await p('POST', 'checkout', { plan: 'year' })).body.error, 'waiver_required');
    const co = await p('POST', 'checkout', { plan: 'year', waiver: true });
    assert.equal(co.body.url, 'https://checkout.stripe.com/c/pay/cs_test_123');
    assert.equal(stripeParams.get('line_items[0][price_data][unit_amount]'), '1499');
    assert.equal(stripeParams.get('client_reference_id'), 'PQRS-TUVW-XYZ2');
    assert.equal((await p('GET', 'order?session=cs_test_123')).body.status, 'open');

    const event = JSON.stringify({ type: 'checkout.session.completed', data: { object: {
      object: 'checkout.session', id: 'cs_test_123', payment_status: 'paid', amount_total: 1499, currency: 'eur',
      customer_details: { email: 'kunde@example.org' } } } });
    const ts = Math.floor(Date.now() / 1000);
    const sign = (secret) => `t=${ts},v1=` + createHmac('sha256', secret).update(`${ts}.${event}`).digest('hex');
    const hook = (sig) => realFetch(base + '/api/v1/stripe/webhook', { method: 'POST', headers: { 'Stripe-Signature': sig }, body: event });
    assert.equal((await hook(sign('wrong'))).status, 400);
    assert.equal((await hook(sign('whsec_test'))).status, 200);
    assert.equal((await hook(sign('whsec_test'))).status, 200);   // duplicate delivery

    const order = (await p('GET', 'order?session=cs_test_123')).body;
    assert.equal(order.status, 'paid');
    assert.match(order.license_code, /^AVIO-/);
    const me = (await p('GET', 'me')).body;
    assert.equal(me.state, 'active');
    assert.equal(Math.round((me.until - Date.now()) / 86400000), 365);
    assert.equal(app.db.prepare("SELECT COUNT(*) AS n FROM licenses WHERE note LIKE 'Shop%'").get().n, 1);
    const orders = (await adminCall('GET', 'orders')).body;
    assert.equal(orders[0].email, 'kunde@example.org');

    // Full refund → licence revoked, device falls back.
    app.db.prepare("UPDATE orders SET payment_intent = 'pi_test_1' WHERE session_id = 'cs_test_123'").run();
    const refund = JSON.stringify({ type: 'charge.refunded', data: { object: { object: 'charge', refunded: true, payment_intent: 'pi_test_1' } } });
    const ts2 = Math.floor(Date.now() / 1000);
    const sig2 = `t=${ts2},v1=` + createHmac('sha256', 'whsec_test').update(`${ts2}.${refund}`).digest('hex');
    assert.equal((await realFetch(base + '/api/v1/stripe/webhook', { method: 'POST', headers: { 'Stripe-Signature': sig2 }, body: refund })).status, 200);
    assert.equal((await adminCall('GET', 'orders')).body[0].status, 'refunded');
    assert.notEqual((await p('GET', 'me')).body.state, 'active');
  } finally {
    globalThis.fetch = realFetch;
  }
});

test('signed app requests: register key, then no secret needed; replay and bare secret refused', async () => {
  const { generateKeyPairSync, sign, createHash, randomBytes } = await import('node:crypto');
  const keys = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const signKey = keys.publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
  const SECRET3 = 's'.repeat(40);
  const ID = 'MNPQ-2345-6789';
  // First contact: secret + public key.
  const first = await call('POST', '/api/v1/device/hello', { device_id: ID, device_secret: SECRET3, sign_key: signKey });
  assert.equal(JSON.parse(first.body.payload).signed_auth, true);
  // The bare secret no longer works.
  assert.equal((await call('POST', '/api/v1/device/hello', { device_id: ID, device_secret: SECRET3 })).status, 401);

  const signed = async (path, bodyObj, overrides = {}) => {
    const raw = JSON.stringify(bodyObj);
    const ts = String(overrides.ts ?? Date.now());
    const nonce = overrides.nonce ?? randomBytes(16).toString('base64url');
    const msg = ['POST', path, ID, ts, nonce, createHash('sha256').update(raw).digest('hex')].join('\n');
    const sig = sign('sha256', Buffer.from(msg), keys.privateKey).toString('base64');
    const res = await fetch(base + path, { method: 'POST', body: raw, headers: { 'Content-Type': 'application/json',
      'X-Avio-Device': ID, 'X-Avio-Time': ts, 'X-Avio-Nonce': nonce, 'X-Avio-Signature': overrides.sig ?? sig } });
    return { status: res.status, body: await res.json() };
  };
  const ok = await signed('/api/v1/device/hello', { model: 'Shield' });
  assert.equal(ok.status, 200);
  assert.equal(JSON.parse(ok.body.payload).device_id, ID);
  assert.equal((await signed('/api/v1/device/inbox', {})).status, 200);
  // Replay of the same nonce, old timestamp, wrong signature.
  const nonce = randomBytes(16).toString('base64url');
  assert.equal((await signed('/api/v1/device/hello', {}, { nonce })).status, 200);
  assert.equal((await signed('/api/v1/device/hello', {}, { nonce })).status, 401);
  assert.equal((await signed('/api/v1/device/hello', {}, { ts: Date.now() - 10 * 60_000 })).status, 401);
  assert.equal((await signed('/api/v1/device/hello', {}, { sig: Buffer.alloc(70).toString('base64') })).status, 403);
});

test('admin can grant a licence to a device directly and assign an existing code', async () => {
  const dev = (await adminCall('GET', 'devices?q=MNPQ-2345-6789')).body[0];
  const granted = await adminCall('PATCH', 'devices/' + dev.id, { action: 'grant', plan: 'days', days: 10 });
  assert.match(granted.body.code, /^AVIO-/);
  let now = (await adminCall('GET', 'devices?q=MNPQ-2345-6789')).body[0];
  assert.equal(now.state, 'active');
  assert.equal(Math.round((now.until - Date.now()) / 86400000), 10);
  const code = (await adminCall('POST', 'licenses', { plan: 'lifetime', count: 1 })).body.codes[0];
  const assigned = await adminCall('PATCH', 'devices/' + dev.id, { action: 'assign', code });
  assert.equal(assigned.body.code, code);
  now = (await adminCall('GET', 'devices?q=MNPQ-2345-6789')).body[0];
  assert.equal(now.license_code, code);
  assert.equal(now.until, null);
});

test('meta: sports, TMDB and EPG only for devices with trial/licence', async () => {
  const ID = 'MT2A-9XFA-3MDP';
  const SEC = 'm'.repeat(40);
  const dev = { device_id: ID, device_secret: SEC };
  // Unknown device → refused.
  assert.equal((await call('POST', '/api/v1/meta/sports', dev)).status, 403);
  assert.equal((await call('POST', '/api/v1/device/hello', { ...dev, model: 'TV' })).status, 200);

  await app.meta.refreshSports();
  const sports = await call('POST', '/api/v1/meta/sports', dev);
  assert.equal(sports.status, 200);
  const names = sports.body.fixtures.map((f) => f.home || f.title);
  assert.deepEqual(names.sort(), ['Bayern München', 'PDC World Championship']);   // Chile filtered out
  const bayern = sports.body.fixtures.find((f) => f.home === 'Bayern München');
  assert.equal(bayern.sport, 'FOOTBALL');
  assert.equal(bayern.league_logo, 'https://media.api-sports.io/l/78.png');
  // TheSportsDB is not asked for football when API-Sports covers it.
  assert.ok(!upstream.calls.some((u) => u.includes('s=Soccer')));
  // A second refresh within the interval asks nobody.
  const before = upstream.calls.length;
  await app.meta.refreshSports();
  assert.equal(upstream.calls.length, before);

  const t1 = await call('POST', '/api/v1/meta/tmdb', { ...dev, path: 'search/movie', params: { query: 'Matrix', language: 'de-DE' } });
  assert.equal(t1.status, 200);
  assert.equal(t1.body.results[0].id, 603);
  const n = upstream.calls.length;
  await call('POST', '/api/v1/meta/tmdb', { ...dev, path: 'search/movie', params: { language: 'de-DE', query: 'Matrix' } });
  assert.equal(upstream.calls.length, n);   // from the cache
  assert.ok(!upstream.calls.at(-1).includes('evil'));
  assert.equal((await call('POST', '/api/v1/meta/tmdb', { ...dev, path: 'account/1' })).status, 400);

  const e = await call('POST', '/api/v1/meta/epg', { ...dev, country: 'DE' });
  assert.equal(e.status, 200);
  assert.equal(e.body.channels.length, 1);
  assert.equal(e.body.channels[0].icon, 'https://x/logo.png');
  const progs = e.body.programmes['Sky.Sport.Bundesliga.de'];
  assert.equal(progs.length, 1);
  assert.equal(progs[0][2], 'Bayern & Dortmund');
  assert.equal((await call('POST', '/api/v1/meta/epg', { ...dev, country: 'XX' })).status, 400);
  // A country epgshare01 has no file for: 404, remembered (asked only once).
  const before404 = upstream.calls.length;
  assert.equal((await call('POST', '/api/v1/meta/epg', { ...dev, country: 'SI' })).status, 404);
  assert.equal((await call('POST', '/api/v1/meta/epg', { ...dev, country: 'SI' })).status, 404);
  assert.equal(upstream.calls.filter((u) => u.includes('SI1')).length, 1);
  assert.ok(upstream.calls.length > before404);
  assert.equal(app.meta.status().sources['epg:SI'].missing, true);

  // Admin sees everything that was fetched.
  const adm = await adminCall('GET', 'sports');
  assert.equal(adm.status, 200);
  assert.equal(adm.body.fixtures.length, 2);
  assert.equal(adm.body.status.api_sports, true);
  assert.equal((await call('GET', '/api/admin/sports')).status, 401);

  // Expired trial → no data.
  app.db.prepare('UPDATE devices SET trial_until = 0 WHERE device_id = ?').run(ID);
  assert.equal((await call('POST', '/api/v1/meta/sports', dev)).status, 402);
});
