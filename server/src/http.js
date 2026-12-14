// Small helpers around node:http: JSON bodies, cookies, rate limits, static files.
import { readFile } from 'node:fs/promises';
import { extname, join, normalize } from 'node:path';

export class HttpError extends Error {
  constructor(status, code, message) {
    super(message || code);
    this.status = status;
    this.code = code;
  }
}

const SECURITY_HEADERS = {
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'same-origin',
  'Permissions-Policy': 'camera=(), microphone=(), geolocation=()',
  'Content-Security-Policy':
    "default-src 'self'; img-src 'self' data: https:; style-src 'self'; script-src 'self'; " +
    "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'"
};

export function send(res, status, body, headers = {}) {
  const isJson = typeof body !== 'string' && !Buffer.isBuffer(body);
  const data = isJson ? JSON.stringify(body) : body;
  res.writeHead(status, {
    ...SECURITY_HEADERS,
    'Content-Type': isJson ? 'application/json; charset=utf-8' : 'text/plain; charset=utf-8',
    'Cache-Control': 'no-store',
    ...headers
  });
  res.end(data);
}

export async function readJson(req, limit = 32 * 1024) {
  const type = req.headers['content-type'] || '';
  if (!type.startsWith('application/json')) throw new HttpError(415, 'json_required');
  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > limit) throw new HttpError(413, 'too_large');
    chunks.push(chunk);
  }
  if (!chunks.length) return {};
  try {
    const value = JSON.parse(Buffer.concat(chunks).toString('utf8'));
    if (value === null || typeof value !== 'object' || Array.isArray(value)) throw new Error();
    return value;
  } catch {
    throw new HttpError(400, 'bad_json');
  }
}

/** Raw request body (for webhook signatures, which cover the exact bytes). */
export async function readRaw(req, limit = 256 * 1024) {
  let size = 0;
  const chunks = [];
  for await (const chunk of req) {
    size += chunk.length;
    if (size > limit) throw new HttpError(413, 'too_large');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks);
}

export function parseCookies(req) {
  const out = {};
  for (const part of (req.headers.cookie || '').split(';')) {
    const i = part.indexOf('=');
    if (i > 0) out[part.slice(0, i).trim()] = decodeURIComponent(part.slice(i + 1).trim());
  }
  return out;
}

/** Client address: behind nginx/Cloudflare from the forwarded headers. */
export function clientIp(req, trustProxy) {
  if (trustProxy) {
    const h = req.headers['cf-connecting-ip'] || req.headers['x-real-ip'] ||
      (req.headers['x-forwarded-for'] || '').split(',')[0];
    if (h) return String(h).trim();
  }
  return req.socket.remoteAddress || 'unknown';
}

export function isHttps(req, trustProxy) {
  return trustProxy && String(req.headers['x-forwarded-proto'] || '').includes('https');
}

/** Fixed-window limiter in memory: max [limit] hits per [windowMs] per key. */
export class RateLimiter {
  constructor(limit, windowMs) {
    this.limit = limit;
    this.windowMs = windowMs;
    this.hits = new Map();
    setInterval(() => {
      const now = Date.now();
      for (const [k, v] of this.hits) if (v.reset < now) this.hits.delete(k);
    }, 60_000).unref();
  }
  check(key) {
    const now = Date.now();
    let entry = this.hits.get(key);
    if (!entry || entry.reset < now) {
      entry = { count: 0, reset: now + this.windowMs };
      this.hits.set(key, entry);
    }
    entry.count++;
    if (entry.count > this.limit) {
      throw new HttpError(429, 'too_many_requests', String(Math.ceil((entry.reset - now) / 1000)));
    }
  }
  reset(key) { this.hits.delete(key); }
}

const TYPES = {
  '.html': 'text/html; charset=utf-8', '.css': 'text/css; charset=utf-8', '.js': 'text/javascript; charset=utf-8',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon', '.webp': 'image/webp', '.json': 'application/json', '.tsv': 'text/tab-separated-values; charset=utf-8'
};

export async function sendStatic(res, root, relPath, cache = true) {
  const safe = normalize(relPath).replace(/^(\.\.[/\\])+/, '');
  const file = join(root, safe);
  if (!file.startsWith(root)) throw new HttpError(404, 'not_found');
  let data;
  try { data = await readFile(file); } catch { throw new HttpError(404, 'not_found'); }
  res.writeHead(200, {
    ...SECURITY_HEADERS,
    'Content-Type': TYPES[extname(file)] || 'application/octet-stream',
    // Scripts, styles and pages are revalidated every time, so a server update
    // is visible at once; fonts and images may be cached for a day.
    'Cache-Control': cache && /\.(ttf|svg|png|webp|ico)$/.test(file) ? 'public, max-age=86400' : 'no-cache'
  });
  res.end(data);
}
