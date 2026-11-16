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
  app = createApp({ dataDir: dir, trustProxy: '0', publicOrigin: '' });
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
