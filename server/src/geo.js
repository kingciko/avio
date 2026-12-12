// Where an IP address is and which internet provider it belongs to, from the free
// DB-IP "lite" databases (CC BY 4.0, https://db-ip.com). The files are downloaded
// once a month into the data folder; lookups stay on this server.
import { openSync, readSync, closeSync, fstatSync, existsSync, mkdirSync, renameSync, statSync, createWriteStream } from 'node:fs';
import { join } from 'node:path';
import { createGunzip } from 'node:zlib';
import { pipeline } from 'node:stream/promises';
import { Readable } from 'node:stream';
import { isIP } from 'node:net';

const MARKER = Buffer.from([0xab, 0xcd, 0xef, ...Buffer.from('MaxMind.com')]);

/** Minimal MaxMind DB (.mmdb) reader: reads from the file on demand, keeps nothing big in memory. */
export class MmdbReader {
  constructor(path) {
    this.fd = openSync(path, 'r');
    this.size = fstatSync(this.fd).size;
    const tailLen = Math.min(this.size, 128 * 1024);
    const tail = this.read(this.size - tailLen, tailLen);
    const at = tail.lastIndexOf(MARKER);
    if (at < 0) throw new Error('not an mmdb file');
    const metaStart = this.size - tailLen + at + MARKER.length;
    this.dataStart = 0;
    this.meta = this.decode(metaStart, metaStart).value;
    const { node_count: nodes, record_size: bits, ip_version: version } = this.meta;
    if (![24, 28, 32].includes(bits)) throw new Error('unsupported record size');
    this.nodes = nodes;
    this.bits = bits;
    this.nodeBytes = bits / 4;
    this.version = version;
    this.dataStart = nodes * this.nodeBytes + 16;
    this.ipv4Start = 0;
    if (version === 6) {
      let node = 0;
      for (let i = 0; i < 96 && node < nodes; i++) node = this.record(node, 0);
      this.ipv4Start = node;
    }
  }

  close() { try { closeSync(this.fd); } catch { /* already closed */ } }

  read(offset, length) {
    const buf = Buffer.alloc(length);
    let done = 0;
    while (done < length) {
      const n = readSync(this.fd, buf, done, length - done, offset + done);
      if (n <= 0) break;
      done += n;
    }
    return buf;
  }

  record(node, bit) {
    const b = this.read(node * this.nodeBytes, this.nodeBytes);
    if (this.bits === 24) return bit ? b.readUIntBE(3, 3) : b.readUIntBE(0, 3);
    if (this.bits === 32) return bit ? b.readUInt32BE(4) : b.readUInt32BE(0);
    // 28 bit: the middle byte holds the top four bits of both records.
    return bit ? ((b[3] & 0x0f) << 24) | b.readUIntBE(4, 3) : (((b[3] & 0xf0) >>> 4) << 24) | b.readUIntBE(0, 3);
  }

  /** The record for [ip] (a string), or null. */
  get(ip) {
    const kind = isIP(ip);
    if (!kind) return null;
    let bytes;
    if (kind === 4) bytes = ip.split('.').map(Number);
    else {
      const mapped = ip.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/i);
      if (mapped) return this.get(mapped[1]);
      bytes = ipv6Bytes(ip);
    }
    let node = kind === 4 && this.version === 6 ? this.ipv4Start : 0;
    if (kind === 6 && this.version === 4) return null;
    const total = bytes.length * 8;
    for (let i = 0; i < total && node < this.nodes; i++) {
      const bit = (bytes[i >> 3] >> (7 - (i & 7))) & 1;
      node = this.record(node, bit);
    }
    if (node <= this.nodes) return null;            // == nodes: not found
    const offset = node - this.nodes - 16;
    return this.decode(this.dataStart + offset, this.dataStart).value;
  }

  /** Decodes one value at absolute [pos]; pointers are relative to [base] (the data section). */
  decode(pos, base) {
    const ctrl = this.read(pos, 1)[0];
    pos += 1;
    let type = ctrl >> 5;
    if (type === 1) {                                   // pointer
      const ss = (ctrl >> 3) & 0x3;
      const vvv = ctrl & 0x7;
      const b = this.read(pos, ss + 1);
      let p;
      if (ss === 0) p = (vvv << 8) | b[0];
      else if (ss === 1) p = ((vvv << 16) | (b[0] << 8) | b[1]) + 2048;
      else if (ss === 2) p = ((vvv << 24) >>> 0) + ((b[0] << 16) | (b[1] << 8) | b[2]) + 526336;
      else p = b.readUInt32BE(0);
      return { value: this.decode(base + p, base).value, next: pos + ss + 1 };
    }
    if (type === 0) { type = 7 + this.read(pos, 1)[0]; pos += 1; }   // extended type
    let size = ctrl & 0x1f;
    if (size >= 29) {
      const extra = size - 28;
      const b = this.read(pos, extra);
      pos += extra;
      if (size === 29) size = 29 + b[0];
      else if (size === 30) size = 285 + b.readUInt16BE(0);
      else size = 65821 + b.readUIntBE(0, 3);
    }
    switch (type) {
      case 2: return { value: this.read(pos, size).toString('utf8'), next: pos + size };
      case 3: return { value: this.read(pos, 8).readDoubleBE(0), next: pos + 8 };
      case 4: return { value: this.read(pos, size), next: pos + size };
      case 5: case 6: case 9: case 10: {
        let v = 0n;
        for (const byte of this.read(pos, size)) v = (v << 8n) | BigInt(byte);
        return { value: v <= BigInt(Number.MAX_SAFE_INTEGER) ? Number(v) : v, next: pos + size };
      }
      case 8: {
        const b = Buffer.alloc(4);
        this.read(pos, size).copy(b, 4 - size);
        return { value: b.readInt32BE(0), next: pos + size };
      }
      case 7: {
        const out = {};
        for (let i = 0; i < size; i++) {
          const k = this.decode(pos, base); pos = k.next;
          const v = this.decode(pos, base); pos = v.next;
          out[k.value] = v.value;
        }
        return { value: out, next: pos };
      }
      case 11: {
        const out = [];
        for (let i = 0; i < size; i++) { const v = this.decode(pos, base); pos = v.next; out.push(v.value); }
        return { value: out, next: pos };
      }
      case 14: return { value: size !== 0, next: pos };
      case 15: return { value: this.read(pos, 4).readFloatBE(0), next: pos + 4 };
      default: return { value: null, next: pos + size };
    }
  }
}

function ipv6Bytes(ip) {
  const [head, tail = ''] = ip.split('::');
  const parts = (s) => (s ? s.split(':') : []);
  let h = parts(head), t = parts(tail);
  // An embedded IPv4 at the end counts as two groups.
  const v4 = (arr) => {
    const last = arr[arr.length - 1];
    if (last && last.includes('.')) {
      const b = last.split('.').map(Number);
      arr.splice(arr.length - 1, 1, ((b[0] << 8) | b[1]).toString(16), ((b[2] << 8) | b[3]).toString(16));
    }
    return arr;
  };
  h = v4(h); t = v4(t);
  const groups = ip.includes('::') ? [...h, ...Array(8 - h.length - t.length).fill('0'), ...t] : h;
  const out = [];
  for (const g of groups) { const n = parseInt(g || '0', 16); out.push(n >> 8, n & 0xff); }
  return out;
}

/** Private, loopback and other non-public addresses have no location. */
export function isPublicIp(ip) {
  const kind = isIP(ip);
  if (kind === 4) {
    const [a, b] = ip.split('.').map(Number);
    return !(a === 10 || a === 127 || a === 0 || (a === 169 && b === 254) || (a === 172 && b >= 16 && b <= 31) ||
      (a === 192 && b === 168) || (a === 100 && b >= 64 && b <= 127) || a >= 224);
  }
  if (kind === 6) {
    const m = ip.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/i);
    if (m) return isPublicIp(m[1]);
    const low = ip.toLowerCase();
    return !(low === '::1' || low === '::' || low.startsWith('fe80') || low.startsWith('fc') || low.startsWith('fd'));
  }
  return false;
}

const DAY = 86_400_000;

/**
 * Geo lookups with monthly refreshed DB-IP lite files in [dir].
 * [fetchImpl] is injectable for tests; [enabled] false turns everything off.
 */
export function createGeo({ dir, enabled = true, fetchImpl = globalThis.fetch, log = () => {} }) {
  const files = { city: join(dir, 'dbip-city-lite.mmdb'), asn: join(dir, 'dbip-asn-lite.mmdb') };
  const readers = {};
  const cache = new Map();
  let refreshing = null;

  function open(kind) {
    if (readers[kind]) return readers[kind];
    if (!existsSync(files[kind])) return null;
    try { readers[kind] = new MmdbReader(files[kind]); } catch (e) { log(`geo ${kind}: ${e.message}`); return null; }
    return readers[kind];
  }

  async function download(kind) {
    const now = new Date();
    // The new month's file appears a few days in: try this month, then the last one.
    for (const back of [0, 1]) {
      const d = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - back, 1));
      const stamp = `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
      const url = `https://download.db-ip.com/free/dbip-${kind}-lite-${stamp}.mmdb.gz`;
      const res = await fetchImpl(url, { signal: AbortSignal.timeout(10 * 60_000) });
      if (!res.ok || !res.body) continue;
      const tmp = files[kind] + '.tmp';
      await pipeline(Readable.fromWeb(res.body), createGunzip(), createWriteStream(tmp));
      readers[kind]?.close();
      delete readers[kind];
      renameSync(tmp, files[kind]);
      cache.clear();
      log(`geo ${kind}: ${stamp} geladen`);
      return true;
    }
    return false;
  }

  /** Downloads missing files and replaces ones older than 32 days. */
  function refresh() {
    if (!enabled || refreshing) return refreshing;
    refreshing = (async () => {
      mkdirSync(dir, { recursive: true });
      for (const kind of ['asn', 'city']) {
        const age = existsSync(files[kind]) ? Date.now() - statSync(files[kind]).mtimeMs : Infinity;
        if (age < 32 * DAY) continue;
        try { await download(kind); } catch (e) { log(`geo ${kind}: ${e.message}`); }
      }
    })().finally(() => { refreshing = null; });
    return refreshing;
  }

  /** { city, region, country, country_code, isp, asn } for a public IP; null when unknown or off. */
  function lookup(ip) {
    if (!enabled || !ip || !isPublicIp(ip)) return null;
    if (cache.has(ip)) return cache.get(ip);
    let out = null;
    try {
      const c = open('city')?.get(ip);
      const a = open('asn')?.get(ip);
      if (c || a) {
        const name = (o) => o?.names?.de || o?.names?.en || null;
        out = {
          city: name(c?.city), region: name(c?.subdivisions?.[0]), country: name(c?.country),
          country_code: c?.country?.iso_code || null,
          isp: a?.autonomous_system_organization || null, asn: a?.autonomous_system_number || null
        };
      }
    } catch (e) { log(`geo lookup: ${e.message}`); }
    if (cache.size > 5000) cache.clear();
    cache.set(ip, out);
    return out;
  }

  function status() {
    return {
      enabled,
      city: existsSync(files.city) ? statSync(files.city).mtimeMs : null,
      asn: existsSync(files.asn) ? statSync(files.asn).mtimeMs : null
    };
  }

  return { refresh, lookup, status, close: () => Object.values(readers).forEach((r) => r.close()) };
}
