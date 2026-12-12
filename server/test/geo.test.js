// The .mmdb reader against two tiny test databases (made with the Python mmdb-writer).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { createGeo, isPublicIp } from '../src/geo.js';

const dir = join(dirname(fileURLToPath(import.meta.url)), 'fixtures');

test('looks up place and provider for IPv4, IPv6 and mapped addresses', () => {
  const geo = createGeo({ dir });
  assert.deepEqual(geo.lookup('93.184.1.2'), {
    city: 'Berlin', region: 'Land Berlin', country: 'Deutschland', country_code: 'DE', isp: 'Deutsche Telekom AG', asn: 3320
  });
  assert.equal(geo.lookup('2a02:8100:1::5').city, 'Istanbul');
  assert.equal(geo.lookup('::ffff:93.184.9.9').city, 'Berlin');
  assert.equal(geo.lookup('8.8.8.8'), null);
  geo.close();
});

test('private and invalid addresses are skipped', () => {
  for (const ip of ['192.168.1.2', '10.0.0.1', '127.0.0.1', '::1', 'fd00::1', 'unknown']) assert.equal(isPublicIp(ip), false, ip);
  assert.equal(isPublicIp('93.184.1.2'), true);
  assert.equal(createGeo({ dir, enabled: false }).lookup('93.184.1.2'), null);
});
