// Passwords (scrypt), random codes and the ECDSA key that signs device status.
import {
  randomBytes, scryptSync, timingSafeEqual, createHash, generateKeyPairSync,
  createPrivateKey, createPublicKey, sign
} from 'node:crypto';
import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const SCRYPT = { N: 16384, r: 8, p: 1 };

export function hashPassword(password) {
  const salt = randomBytes(16);
  const hash = scryptSync(password, salt, 64, SCRYPT);
  return `scrypt$${salt.toString('base64')}$${hash.toString('base64')}`;
}

export function verifyPassword(password, stored) {
  const [kind, salt, hash] = String(stored).split('$');
  if (kind !== 'scrypt' || !salt || !hash) return false;
  const expected = Buffer.from(hash, 'base64');
  const actual = scryptSync(String(password), Buffer.from(salt, 'base64'), expected.length, SCRYPT);
  return timingSafeEqual(expected, actual);
}

export const sha256 = (s) => createHash('sha256').update(String(s)).digest('hex');
export const randomToken = () => randomBytes(32).toString('base64url');

// No easily confused characters (0/O, 1/I/L).
export const ALPHABET = 'ABCDEFGHJKMNPQRSTUVWXYZ23456789';

function randomChars(n) {
  let out = '';
  while (out.length < n) {
    for (const b of randomBytes(n * 2)) {
      if (b < 248 && out.length < n) out += ALPHABET[b % 31];   // 248 = 8 × 31: no modulo bias
    }
  }
  return out;
}

export const newLicenseCode = () => `AVIO-${randomChars(4)}-${randomChars(4)}-${randomChars(4)}`;

/** "avio k7q2 9xfa …" → "AVIO-K7Q2-9XFA-…", or null. */
export function normaliseCode(input) {
  const raw = String(input || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  const body = raw.startsWith('AVIO') ? raw.slice(4) : raw;
  if (body.length !== 12) return null;
  return `AVIO-${body.slice(0, 4)}-${body.slice(4, 8)}-${body.slice(8, 12)}`;
}

/** Device ids look like K7Q2-9XFA-3MDP (made by the app). */
export function normaliseDeviceId(input) {
  const raw = String(input || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (raw.length !== 12) return null;
  for (const c of raw) if (!ALPHABET.includes(c)) return null;
  return `${raw.slice(0, 4)}-${raw.slice(4, 8)}-${raw.slice(8, 12)}`;
}

/**
 * Loads the signing key (ECDSA P-256, checkable on every Android version)
 * from DATA_DIR, or creates it on first start.
 */
export function loadSigningKey(dataDir) {
  const file = join(dataDir, 'signing-key.pem');
  if (!existsSync(file)) {
    const { privateKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
    writeFileSync(file, privateKey.export({ type: 'pkcs8', format: 'pem' }), { mode: 0o600 });
  }
  const privateKey = createPrivateKey(readFileSync(file));
  const publicKey = createPublicKey(privateKey);
  // Public key as base64 X.509/SPKI – this one is built into the app.
  const spki = publicKey.export({ type: 'spki', format: 'der' }).toString('base64');
  return {
    publicKeyRaw: spki,
    // DER-encoded ECDSA signature = what Java's "SHA256withECDSA" expects.
    sign: (text) => sign('sha256', Buffer.from(text, 'utf8'), privateKey).toString('base64')
  };
}

/** Device keys look like 4Q7M-K2PX-9ABC (made by the app, shown to the customer). */
export function normaliseDeviceKey(input) {
  const raw = String(input || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (raw.length !== 12) return null;
  for (const c of raw) if (!ALPHABET.includes(c)) return null;
  return `${raw.slice(0, 4)}-${raw.slice(4, 8)}-${raw.slice(8, 12)}`;
}
