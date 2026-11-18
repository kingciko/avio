// Data hub for the app: sports fixtures (API-Sports + TheSportsDB), a caching
// TMDB proxy and compact extra EPG files (epgshare01). The API keys stay on
// this server; apps with a valid trial/licence fetch the prepared data here.
//
// Everything works without keys too: missing sources are simply skipped and
// the app falls back to what it can do on its own.
import { createGunzip, gzipSync } from 'node:zlib';
import { mkdirSync, existsSync, statSync, readFileSync, writeFileSync, renameSync, createReadStream, createWriteStream } from 'node:fs';
import { join } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { Readable } from 'node:stream';
import { createHash } from 'node:crypto';
import { HttpError } from './http.js';

const HOUR = 3_600_000;
const DAY = 24 * HOUR;

// ---------------------------------------------------------------- config

export function metaConfig(env = process.env) {
  const list = (v, d) => String(v ?? d).split(',').map((s) => s.trim()).filter(Boolean);
  return {
    apiSportsKey: String(env.APISPORTS_KEY || '').trim(),
    apiSportsDailyLimit: Number(env.APISPORTS_DAILY_LIMIT || 95),
    apiSportsRefreshHours: Number(env.APISPORTS_REFRESH_HOURS || 3),
    apiSportsLiveMinutes: Number(env.APISPORTS_LIVE_MINUTES || 20),
    apiSportsSports: list(env.APISPORTS_SPORTS, 'football,basketball,hockey,handball,volleyball,american-football'),
    countries: list(env.SPORTS_COUNTRIES,
      'Germany,England,Spain,Italy,France,Turkey,Netherlands,Portugal,Austria,Switzerland,Belgium,Scotland,World,Europe,USA'),
    sportsDbKey: String(env.SPORTSDB_KEY || '123').trim(),
    sportsDbRefreshHours: Number(env.SPORTSDB_REFRESH_HOURS || 0),   // 0 = automatic (premium 2 h, free 6 h)
    sportsDbLiveMinutes: Number(env.SPORTSDB_LIVE_MINUTES || 3),
    tmdbKey: String(env.TMDB_API_KEY || '').trim(),
    tmdbTtlDays: Number(env.TMDB_CACHE_DAYS || 7),
    epgMaxAgeHours: Number(env.EPG_MAX_AGE_HOURS || 20),
    epgCountries: list(env.EPG_COUNTRIES, '')
  };
}

// ---------------------------------------------------------------- helpers

const ISO = (ms) => new Date(ms).toISOString().slice(0, 10);

async function fetchJson(fetchImpl, url, headers = {}, timeout = 20_000) {
  const res = await fetchImpl(url, { headers: { Accept: 'application/json', ...headers }, signal: AbortSignal.timeout(timeout) });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* handled below */ }
  if (!res.ok) {
    const err = new Error(`HTTP ${res.status}`);
    err.status = res.status;
    err.body = json;
    throw err;
  }
  if (json === null) throw new Error('bad json');
  return { json, headers: res.headers };
}

/** "FC Bayern München" → "bayern munchen" (for de-duplicating sources). */
export function teamKey(name) {
  return String(name || '').toLowerCase()
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .replace(/ß/g, 'ss').replace(/ı/g, 'i')
    .replace(/\b(fc|sc|sv|cf|ac|afc|ssc|bk|fk|sk|vfb|vfl|tsg|tsv|1\.|club|de|calcio|cd|ud|rc|as|ss|us|sporting)\b/g, ' ')
    .replace(/[^a-z0-9]+/g, ' ').trim();
}

// ---------------------------------------------------------------- sports

// API-Sports products: host + path + how to read one game.
const API_SPORTS = {
  football: { host: 'v3.football.api-sports.io', path: 'fixtures', sport: 'FOOTBALL' },
  basketball: { host: 'v1.basketball.api-sports.io', path: 'games', sport: 'BASKETBALL' },
  hockey: { host: 'v1.hockey.api-sports.io', path: 'games', sport: 'ICE_HOCKEY' },
  handball: { host: 'v1.handball.api-sports.io', path: 'games', sport: 'HANDBALL' },
  volleyball: { host: 'v1.volleyball.api-sports.io', path: 'games', sport: 'VOLLEYBALL' },
  'american-football': { host: 'v1.american-football.api-sports.io', path: 'games', sport: 'AMERICAN_FOOTBALL' },
  rugby: { host: 'v1.rugby.api-sports.io', path: 'games', sport: 'RUGBY' },
  baseball: { host: 'v1.baseball.api-sports.io', path: 'games', sport: 'BASEBALL' }
};

const SCHEDULED = new Set(['NS', 'TBD', 'NOT STARTED']);
const FINISHED = new Set(['FT', 'AET', 'PEN', 'AOT', 'AP', 'AW', 'AWD', 'WO', 'MATCH FINISHED', 'FINISHED', 'AFTER OT', 'AFTER PENALTIES']);
const CANCELLED = new Set(['PST', 'POST', 'CANC', 'ABD', 'INTR', 'POSTPONED', 'CANCELLED', 'ABANDONED']);

export function normStatus(short) {
  const s = String(short || '').trim().toUpperCase();
  if (!s || SCHEDULED.has(s)) return 'scheduled';
  if (FINISHED.has(s)) return 'finished';
  if (CANCELLED.has(s)) return 'cancelled';
  return 'live';
}

const num = (v) => (v === null || v === undefined || v === '' || Number.isNaN(Number(v)) ? null : Number(v));
const score = (v) => (v && typeof v === 'object' ? num(v.total) : num(v));

/** One API-Sports item → our fixture shape (null if unusable). */
export function fromApiSports(kind, item) {
  const def = API_SPORTS[kind];
  if (!def || !item) return null;
  let id, start, statusShort, elapsed, league, country, leagueLogo, home, away, sh, sa;
  if (kind === 'football') {
    id = item.fixture?.id; start = Date.parse(item.fixture?.date);
    statusShort = item.fixture?.status?.short; elapsed = num(item.fixture?.status?.elapsed);
    league = item.league?.name; country = item.league?.country; leagueLogo = item.league?.logo;
    home = item.teams?.home; away = item.teams?.away; sh = num(item.goals?.home); sa = num(item.goals?.away);
  } else if (kind === 'american-football') {
    id = item.game?.id;
    start = item.game?.date?.timestamp ? item.game.date.timestamp * 1000 : Date.parse(item.game?.date?.date);
    statusShort = item.game?.status?.short; elapsed = num(item.game?.status?.timer);
    league = item.league?.name; country = item.league?.country?.name; leagueLogo = item.league?.logo;
    home = item.teams?.home; away = item.teams?.away; sh = score(item.scores?.home); sa = score(item.scores?.away);
  } else {
    id = item.id;
    start = item.timestamp ? item.timestamp * 1000 : Date.parse(item.date);
    statusShort = item.status?.short; elapsed = num(item.status?.timer);
    league = item.league?.name; country = item.country?.name; leagueLogo = item.league?.logo;
    home = item.teams?.home; away = item.teams?.away; sh = score(item.scores?.home); sa = score(item.scores?.away);
  }
  if (!id || !Number.isFinite(start) || !home?.name || !away?.name) return null;
  return {
    id: `as-${kind}-${id}`, sport: def.sport, league: league || null, country: country || null,
    home: home.name, away: away.name, title: null, start,
    status: normStatus(statusShort), elapsed, score_home: sh, score_away: sa,
    home_logo: home.logo || null, away_logo: away.logo || null, league_logo: leagueLogo || null, source: 'api-sports'
  };
}

// TheSportsDB sport names → app sports.
const SPORTSDB_SPORTS = {
  Soccer: 'FOOTBALL', Basketball: 'BASKETBALL', 'Ice Hockey': 'ICE_HOCKEY', 'American Football': 'AMERICAN_FOOTBALL',
  Handball: 'HANDBALL', Volleyball: 'VOLLEYBALL', Tennis: 'TENNIS', Motorsport: 'MOTORSPORT', Fighting: 'FIGHT',
  Darts: 'DARTS', Snooker: 'SNOOKER', Cycling: 'CYCLING', Golf: 'GOLF', Rugby: 'RUGBY', Cricket: 'CRICKET',
  Baseball: 'BASEBALL', Athletics: 'ATHLETICS', Skiing: 'WINTER', 'Winter Sports': 'WINTER'
};
const COVERED_BY_API_SPORTS = { football: 'Soccer', basketball: 'Basketball', hockey: 'Ice Hockey', handball: 'Handball',
  volleyball: 'Volleyball', 'american-football': 'American Football', rugby: 'Rugby', baseball: 'Baseball' };

export function fromSportsDb(e) {
  const sport = SPORTSDB_SPORTS[e?.strSport];
  if (!sport || !e.idEvent) return null;
  let ts = e.strTimestamp || (e.dateEvent && e.strTime ? `${e.dateEvent}T${e.strTime}` : null);
  if (!ts) return null;
  if (!/[zZ]|[+-]\d\d:?\d\d$/.test(ts)) ts += 'Z';
  const start = Date.parse(ts);
  if (!Number.isFinite(start)) return null;
  const teams = !!(e.strHomeTeam && e.strAwayTeam);
  const status = e.strStatus ? normStatus(e.strStatus) : (num(e.intHomeScore) !== null ? 'finished' : 'scheduled');
  return {
    id: `tsdb-${e.idEvent}`, sport, league: e.strLeague || null, country: e.strCountry || null,
    home: teams ? e.strHomeTeam : null, away: teams ? e.strAwayTeam : null, title: teams ? null : (e.strEvent || null),
    start, status, elapsed: null, score_home: num(e.intHomeScore), score_away: num(e.intAwayScore),
    home_logo: e.strHomeTeamBadge || null, away_logo: e.strAwayTeamBadge || null, league_logo: e.strLeagueBadge || null,
    source: 'thesportsdb',
    // Ids for looking up missing badges (not sent to the app).
    _ids: { home: e.idHomeTeam || null, away: e.idAwayTeam || null, league: e.idLeague || null }
  };
}

/** Same match from two sources? (sport, both teams, kickoff within 45 min) */
function sameMatch(a, b) {
  if (a.sport !== b.sport || Math.abs(a.start - b.start) > 45 * 60_000) return false;
  if (!a.home || !b.home) return a.title && b.title && teamKey(a.title) === teamKey(b.title);
  return sameTeam(a.home, b.home) && sameTeam(a.away, b.away);
}

const GENERIC_TEAM_WORDS = new Set(['united', 'city', 'real', 'borussia', 'eintracht', 'dynamo', 'dinamo', 'athletic', 'atletico',
  'olympique', 'racing', 'union', 'sporting', 'town', 'county', 'rovers', 'wanderers', 'saint', 'stade', 'inter', 'young', 'boys']);
/** "Bayern München" = "Bayern Munich", "Borussia Mönchengladbach" ≠ "Borussia Dortmund". */
export function sameTeam(a, b) {
  const ka = teamKey(a), kb = teamKey(b);
  if (ka === kb) return true;
  const wb = new Set(kb.split(' '));
  return ka.split(' ').some((w) => w.length >= 4 && !GENERIC_TEAM_WORDS.has(w) && wb.has(w));
}

export function mergeFixtures(primary, secondary) {
  const out = primary.map((f) => ({ ...f }));
  for (const f of secondary) {
    const same = out.find((g) => sameMatch(g, f));
    if (!same) { out.push(f); continue; }
    // Same game from both sources: keep API-Sports, add TheSportsDB's TV channels and missing logos.
    if (f.tv?.length) same.tv = [...(same.tv || []), ...f.tv];
    same.home_logo ||= f.home_logo; same.away_logo ||= f.away_logo; same.league_logo ||= f.league_logo;
  }
  return out.sort((a, b) => a.start - b.start);
}

/** One TV listing of TheSportsDB (premium) → { event, channel, country }. */
export function fromTvListing(t) {
  const event = t?.idEvent ? String(t.idEvent) : null;
  const channel = String(t?.strChannel || '').trim();
  if (!event || !channel) return null;
  return { event, channel, country: t.strCountry || null };
}

/** v2 live score row → { id, status, elapsed, score_home, score_away }. */
export function fromLiveScore(l) {
  if (!l?.idEvent) return null;
  const progress = String(l.strProgress ?? '').match(/\d+/);
  const status = normStatus(l.strStatus || (progress ? 'LIVE' : 'NS'));
  return { id: `tsdb-${l.idEvent}`, status, elapsed: progress ? Number(progress[0]) : null,
    score_home: num(l.intHomeScore), score_away: num(l.intAwayScore) };
}

// ---------------------------------------------------------------- the hub

export function createMeta(db, dataDir, options = {}) {
  const cfg = options.config || metaConfig();
  const fetchImpl = options.fetch || globalThis.fetch;
  const now = options.now || Date.now;
  const epgDir = join(dataDir, 'epg');
  mkdirSync(epgDir, { recursive: true });

  db.exec(`CREATE TABLE IF NOT EXISTS meta_cache (
    key TEXT PRIMARY KEY, value TEXT NOT NULL, fetched_at INTEGER NOT NULL
  )`);
  const getRow = db.prepare('SELECT value, fetched_at FROM meta_cache WHERE key = ?');
  const putRow = db.prepare(`INSERT INTO meta_cache(key, value, fetched_at) VALUES(?, ?, ?)
    ON CONFLICT(key) DO UPDATE SET value = excluded.value, fetched_at = excluded.fetched_at`);
  const cacheGet = (key) => getRow.get(key) || null;
  const cachePut = (key, value) => putRow.run(key, typeof value === 'string' ? value : JSON.stringify(value), now());

  // Status shown in the admin panel.
  const state = { sources: {} };
  const note = (name, patch) => { state.sources[name] = { ...(state.sources[name] || {}), ...patch }; };

  // ---------- API-Sports (per product: own daily quota)
  function quotaKey(kind) { return `as-quota:${kind}:${ISO(now())}`; }
  function used(kind) { return Number(cacheGet(quotaKey(kind))?.value || 0); }
  function spend(kind) { cachePut(quotaKey(kind), String(used(kind) + 1)); }

  async function apiSportsDay(kind, day) {
    const def = API_SPORTS[kind];
    if (used(kind) >= cfg.apiSportsDailyLimit) throw new Error('daily limit reached');
    spend(kind);
    const url = `https://${def.host}/${def.path}?date=${day}&timezone=UTC`;
    const { json, headers } = await fetchJson(fetchImpl, url, { 'x-apisports-key': cfg.apiSportsKey });
    const remaining = headers.get?.('x-ratelimit-requests-remaining');
    if (remaining != null) note('api-sports:' + kind, { remaining: Number(remaining) });
    const errors = json.errors && (Array.isArray(json.errors) ? json.errors : Object.values(json.errors));
    if (errors && errors.length) throw new Error(String(errors[0]).slice(0, 200));
    const countries = new Set(cfg.countries.map((c) => c.toLowerCase()));
    return (json.response || [])
      .map((item) => fromApiSports(kind, item))
      .filter((f) => f && (!countries.size || !f.country || countries.has(f.country.toLowerCase())));
  }

  /** Refreshes one product; `live` only re-reads today while games run. */
  async function refreshApiSports(kind, live = false) {
    const key = `as-fixtures:${kind}`;
    const old = JSON.parse(cacheGet(key)?.value || '{}');
    const t = now();
    const days = live ? [ISO(t)] : [ISO(t), ISO(t + DAY)];
    const byDay = { ...(old.byDay || {}) };
    for (const day of days) byDay[day] = await apiSportsDay(kind, day);
    for (const day of Object.keys(byDay)) if (day < ISO(t - DAY)) delete byDay[day];
    cachePut(key, { byDay, full: live ? old.full || t : t, live: t });
    note('api-sports:' + kind, { ok: t, error: null, used_today: used(kind), fixtures: Object.values(byDay).flat().length });
  }

  function apiSportsDue(kind) {
    const row = cacheGet(`as-fixtures:${kind}`);
    const t = now();
    if (!row) return 'full';
    const data = JSON.parse(row.value);
    if (t - (data.full || 0) >= cfg.apiSportsRefreshHours * HOUR || !data.byDay?.[ISO(t)]) return 'full';
    // Live scores: only while a game of this sport is (or should be) running.
    const running = Object.values(data.byDay || {}).flat().some((f) =>
      f.status !== 'finished' && f.status !== 'cancelled' && f.start <= t + 5 * 60_000 && f.start >= t - 4 * HOUR);
    if (running && t - (data.live || 0) >= cfg.apiSportsLiveMinutes * 60_000) return 'live';
    return null;
  }

  // ---------- TheSportsDB (free key "123" works with fewer results; premium: all games, TV channels, live scores)
  const premium = !!cfg.sportsDbKey && !['123', '3', '1'].includes(cfg.sportsDbKey);
  const sportsDbHours = cfg.sportsDbRefreshHours || (premium ? 2 : 6);
  const v1 = (path) => `https://www.thesportsdb.com/api/v1/json/${encodeURIComponent(cfg.sportsDbKey)}/${path}`;

  async function refreshSportsDb() {
    const t = now();
    // Premium covers every sport (and knows the TV channels); the free key only what API-Sports doesn't.
    const skip = new Set(cfg.apiSportsKey && !premium ? cfg.apiSportsSports.map((k) => COVERED_BY_API_SPORTS[k]).filter(Boolean) : []);
    const sports = Object.keys(SPORTSDB_SPORTS).filter((s) => !skip.has(s) && s !== 'Winter Sports');
    const countries = new Set(cfg.countries.map((c) => c.toLowerCase()));
    const list = [];
    let errors = 0, lastError = null;
    for (const day of [ISO(t), ISO(t + DAY)]) {
      for (const s of sports) {
        try {
          const url = v1(`eventsday.php?d=${day}&s=${encodeURIComponent(s)}`);
          const { json } = await fetchJson(fetchImpl, url);
          for (const e of json.events || []) {
            const f = fromSportsDb(e);
            // Team sports with a country only from the configured countries.
            if (f && (!f.home || !f.country || !countries.size || countries.has(f.country.toLowerCase()) || f.sport !== 'FOOTBALL')) list.push(f);
          }
        } catch (e) { errors++; lastError = e.message; }
        // Free key: 30 requests/min, premium: 100/min.
        if (options.sportsDbDelay !== 0) await new Promise((r) => setTimeout(r, options.sportsDbDelay ?? (premium ? 700 : 2200)));
      }
    }
    await fillBadges(list);
    // Premium: which TV channel shows which event (all countries).
    let tvCount = 0;
    if (premium) {
      const byEvent = {};
      for (const day of [ISO(t), ISO(t + DAY)]) {
        try {
          const { json } = await fetchJson(fetchImpl, v1(`eventstv.php?d=${day}`));
          for (const row of json.tvevents || json.tvevent || json.events || []) {
            const tv = fromTvListing(row);
            if (!tv) continue;
            const list2 = (byEvent[tv.event] ||= []);
            if (!list2.some((x) => x.channel === tv.channel)) { list2.push({ channel: tv.channel, country: tv.country }); tvCount++; }
          }
        } catch (e) { errors++; lastError = 'TV: ' + e.message; }
      }
      for (const f of list) {
        const tv = byEvent[f.id.replace(/^tsdb-/, '')];
        if (tv) f.tv = tv.slice(0, 40);
      }
    }
    cachePut('tsdb-fixtures', { list, at: t });
    note('thesportsdb', { ok: t, error: errors ? `${errors} Fehler, zuletzt: ${lastError}` : null, fixtures: list.length,
      premium, tv: tvCount });
  }

  /**
   * Team and league badges: the day lists often come without them, so they are
   * looked up once per team/league and kept 30 days.
   */
  async function fillBadges(list) {
    let budget = premium ? 250 : 25;
    const lookup = async (kind, id) => {
      if (!id) return null;
      const key = `tsdb-badge:${kind}:${id}`;
      const row = cacheGet(key);
      if (row && now() - row.fetched_at < 30 * DAY) return row.value || null;
      if (budget-- <= 0) return null;
      let url = '';
      try {
        const { json } = await fetchJson(fetchImpl, v1(kind === 'team' ? `lookupteam.php?id=${encodeURIComponent(id)}` : `lookupleague.php?id=${encodeURIComponent(id)}`));
        const o = (kind === 'team' ? json.teams : json.leagues)?.[0] || {};
        url = o.strBadge || o.strTeamBadge || o.strLogo || '';
      } catch { return null; }
      cachePut(key, url);
      if (options.sportsDbDelay !== 0) await new Promise((r) => setTimeout(r, options.sportsDbDelay ?? (premium ? 700 : 2200)));
      return url || null;
    };
    for (const f of list) {
      const ids = f._ids || {};
      if (!f.home_logo && f.home) f.home_logo = await lookup('team', ids.home);
      if (!f.away_logo && f.away) f.away_logo = await lookup('team', ids.away);
      if (!f.league_logo) f.league_logo = await lookup('league', ids.league);
      delete f._ids;
    }
  }

  function sportsDbDue() {
    const row = cacheGet('tsdb-fixtures');
    return !row || now() - JSON.parse(row.value).at >= sportsDbHours * HOUR;
  }

  /** Premium live scores (v2), only while TheSportsDB games are running. */
  async function refreshSportsDbLive() {
    const t = now();
    const list = JSON.parse(cacheGet('tsdb-fixtures')?.value || '{"list":[]}').list;
    const running = list.some((f) => f.status !== 'finished' && f.start <= t + 5 * 60_000 && f.start >= t - 5 * HOUR);
    const last = JSON.parse(cacheGet('tsdb-live')?.value || '{"at":0}').at;
    if (!running || t - last < cfg.sportsDbLiveMinutes * 60_000) return;
    const res = await fetchImpl('https://www.thesportsdb.com/api/v2/json/livescore/all', {
      headers: { Accept: 'application/json', 'X-API-KEY': cfg.sportsDbKey }, signal: AbortSignal.timeout(20_000)
    });
    if (!res.ok) throw new Error(`Live: HTTP ${res.status}`);
    const json = await res.json();
    const byId = {};
    for (const row of json.livescore || json.livescores || []) {
      const l = fromLiveScore(row);
      if (l) byId[l.id] = l;
    }
    cachePut('tsdb-live', { at: t, byId });
    note('thesportsdb', { live_at: t, live: Object.keys(byId).length });
  }

  let sportsRunning = null;
  /** Does whatever is due; safe to call often. */
  function refreshSports() {
    if (sportsRunning) return sportsRunning;
    sportsRunning = (async () => {
      if (cfg.apiSportsKey) {
        for (const kind of cfg.apiSportsSports) {
          if (!API_SPORTS[kind]) continue;
          const due = apiSportsDue(kind);
          if (!due) continue;
          try { await refreshApiSports(kind, due === 'live'); } catch (e) { note('api-sports:' + kind, { error: e.message, error_at: now() }); }
        }
      }
      if (sportsDbDue()) {
        try { await refreshSportsDb(); } catch (e) { note('thesportsdb', { error: e.message, error_at: now() }); }
      }
      if (premium) {
        try { await refreshSportsDbLive(); } catch (e) { note('thesportsdb', { error: e.message, error_at: now() }); }
      }
    })().finally(() => { sportsRunning = null; });
    return sportsRunning;
  }

  /** Fixtures from 4 h ago to 48 h ahead, API-Sports first. `all`: everything fetched (admin view). */
  function sports({ all = false } = {}) {
    const t = now();
    const primary = [];
    for (const kind of cfg.apiSportsSports) {
      const row = cacheGet(`as-fixtures:${kind}`);
      if (row) primary.push(...Object.values(JSON.parse(row.value).byDay || {}).flat());
    }
    const live = JSON.parse(cacheGet('tsdb-live')?.value || '{"byId":{}}');
    const fresh = t - (live.at || 0) < 30 * 60_000;
    const secondary = JSON.parse(cacheGet('tsdb-fixtures')?.value || '{"list":[]}').list.map((f) => {
      const l = fresh && live.byId?.[f.id];
      if (l) return { ...f, status: l.status, elapsed: l.elapsed, score_home: l.score_home ?? f.score_home, score_away: l.score_away ?? f.score_away };
      return f;
    });
    const seen = new Set();
    const inWindow = (f) => !seen.has(f.id) && seen.add(f.id) &&
      (all || (f.start >= t - 4 * HOUR && f.start <= t + 48 * HOUR && f.status !== 'cancelled'));
    return { v: 1, generated: t, fixtures: mergeFixtures(primary.filter(inWindow), secondary.filter(inWindow)) };
  }

  // ---------- TMDB proxy
  const TMDB_PATH = /^(trending\/(movie|tv|all)\/(day|week)|search\/(movie|tv)|(movie|tv)\/\d{1,9}\/(credits|aggregate_credits|videos|content_ratings|release_dates)|person\/\d{1,9}\/combined_credits|(movie|tv|person)\/\d{1,9})$/;
  const TMDB_PARAMS = new Set(['query', 'year', 'first_air_date_year', 'language', 'include_video_language', 'page', 'include_adult']);
  const tmdbInflight = new Map();

  async function tmdb(path, params) {
    if (!cfg.tmdbKey) throw new HttpError(503, 'tmdb_not_configured');
    path = String(path || '');
    if (!TMDB_PATH.test(path)) throw new HttpError(400, 'bad_path');
    const q = new URLSearchParams();
    for (const k of Object.keys(params || {}).sort()) {
      const v = params[k];
      if (!TMDB_PARAMS.has(k) || v === null || v === undefined) continue;
      const s = String(v);
      if (s.length > 200) throw new HttpError(400, 'bad_params');
      q.set(k, s);
    }
    const key = 'tmdb:' + path + '?' + q.toString();
    const row = cacheGet(key);
    if (row && now() - row.fetched_at < cfg.tmdbTtlDays * DAY) return row.value;
    if (tmdbInflight.has(key)) return tmdbInflight.get(key);
    const job = (async () => {
      const headers = {};
      const qs = new URLSearchParams(q);
      if (cfg.tmdbKey.length <= 40) qs.set('api_key', cfg.tmdbKey); else headers.Authorization = 'Bearer ' + cfg.tmdbKey;
      try {
        const { json } = await fetchJson(fetchImpl, `https://api.themoviedb.org/3/${path}?${qs}`, headers, 15_000);
        const text = JSON.stringify(json);
        cachePut(key, text);
        note('tmdb', { ok: now(), error: null });
        return text;
      } catch (e) {
        note('tmdb', { error: e.message, error_at: now() });
        if (row) return row.value;   // stale is better than nothing
        throw new HttpError(e.status === 404 ? 404 : 502, e.status === 404 ? 'not_found' : 'upstream_error');
      }
    })().finally(() => tmdbInflight.delete(key));
    tmdbInflight.set(key, job);
    return job;
  }

  // ---------- extra EPG (epgshare01, one file per country)
  const EPG_CODES = new Set(['DE', 'AT', 'CH', 'TR', 'UK', 'US', 'CA', 'IE', 'AU', 'FR', 'BE', 'NL', 'ES', 'PT', 'IT', 'PL', 'GR',
    'SE', 'NO', 'DK', 'FI', 'RO', 'HU', 'CZ', 'SK', 'HR', 'RS', 'BG', 'AL', 'BA', 'MK', 'SI']);
  const epgJobs = new Map();

  function epgFiles(code) {
    return { gz: join(epgDir, `src_${code}.xml.gz`), out: join(epgDir, `${code}.json.gz`) };
  }
  const age = (file) => (existsSync(file) ? now() - statSync(file).mtimeMs : Infinity);

  async function downloadEpg(code, file) {
    const url = `https://epgshare01.online/epgshare01/epg_ripper_${code}1.xml.gz`;
    const res = await fetchImpl(url, { signal: AbortSignal.timeout(5 * 60_000) });
    if (res.status === 404) {
      // epgshare01 has no guide for this country: remember it for a day.
      cachePut('epg-missing:' + code, '1');
      const err = new Error('missing');
      err.missing = true;
      throw err;
    }
    if (!res.ok || !res.body) throw new Error(`HTTP ${res.status}`);
    const tmp = file + '.part';
    await pipeline(Readable.fromWeb(res.body), createWriteStream(tmp));
    renameSync(tmp, file);
  }

  async function buildEpg(code) {
    const { gz, out } = epgFiles(code);
    if (age(gz) >= cfg.epgMaxAgeHours * HOUR) await downloadEpg(code, gz);
    const data = await parseXmltv(createReadStream(gz).pipe(createGunzip()), now());
    const body = gzipSync(JSON.stringify({ v: 1, country: code, generated: now(), ...data }));
    writeFileSync(out + '.part', body);
    renameSync(out + '.part', out);
    note('epg:' + code, { ok: now(), error: null, channels: data.channels.length });
  }

  /** Compact EPG of one country as gzip'ed JSON (built at most every 6 h). */
  async function epg(code) {
    code = String(code || '').toUpperCase();
    if (!EPG_CODES.has(code)) throw new HttpError(400, 'bad_country');
    const { out } = epgFiles(code);
    const missing = cacheGet('epg-missing:' + code);
    if (missing && now() - missing.fetched_at < DAY && !existsSync(out)) throw new HttpError(404, 'epg_not_available');
    const fresh = age(out) < 6 * HOUR;
    if (!fresh) {
      if (!epgJobs.has(code)) {
        epgJobs.set(code, buildEpg(code)
          .catch((e) => {
            note('epg:' + code, e.missing
              ? { error: null, missing: true, checked: now() }
              : { error: e.message, error_at: now() });
            throw e;
          })
          .finally(() => epgJobs.delete(code)));
      }
      const job = epgJobs.get(code);
      // An older file is served right away; the new one is built in the background.
      if (existsSync(out)) job.catch(() => {});
      else {
        try { await job; } catch (e) { throw e.missing ? new HttpError(404, 'epg_not_available') : new HttpError(502, 'epg_unavailable'); }
      }
    }
    const body = readFileSync(out);
    return { body, etag: '"' + createHash('sha1').update(body).digest('hex').slice(0, 20) + '"' };
  }

  // ---------- schedule
  let timer = null;
  function start() {
    const tick = () => {
      refreshSports().catch(() => {});
      for (const code of cfg.epgCountries) epg(code).catch(() => {});
      db.prepare("DELETE FROM meta_cache WHERE key LIKE 'tmdb:%' AND fetched_at < ?").run(now() - 2 * cfg.tmdbTtlDays * DAY);
      db.prepare("DELETE FROM meta_cache WHERE key LIKE 'as-quota:%' AND fetched_at < ?").run(now() - 3 * DAY);
    };
    setTimeout(tick, 5_000).unref();
    timer = setInterval(tick, 5 * 60_000);
    timer.unref();
  }
  function stop() { if (timer) clearInterval(timer); }

  function status() {
    return {
      api_sports: !!cfg.apiSportsKey, sportsdb: !!cfg.sportsDbKey, sportsdb_premium: premium, tmdb: !!cfg.tmdbKey,
      sports: cfg.apiSportsSports, countries: cfg.countries, daily_limit: cfg.apiSportsDailyLimit,
      sources: state.sources
    };
  }

  return { sports, refreshSports, tmdb, epg, start, stop, status, config: cfg };
}

// ---------------------------------------------------------------- XMLTV

const ENTITIES = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'" };
function unescapeXml(s) {
  return s.replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1')
    .replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (m, e) => {
      if (e[0] === '#') { const n = e[1] === 'x' || e[1] === 'X' ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10); return Number.isFinite(n) ? String.fromCodePoint(n) : m; }
      return ENTITIES[e.toLowerCase()] ?? m;
    });
}
function attr(tag, name) {
  const m = tag.match(new RegExp(`\\s${name}\\s*=\\s*("([^"]*)"|'([^']*)')`));
  return m ? unescapeXml(m[2] ?? m[3]) : null;
}
function texts(xml, name) {
  const out = [];
  const re = new RegExp(`<${name}\\b[^>]*>([\\s\\S]*?)</${name}>`, 'g');
  let m;
  while ((m = re.exec(xml))) out.push(unescapeXml(m[1]).trim());
  return out;
}
/** "20261117183000 +0100" → epoch ms */
export function xmltvTime(s) {
  const m = String(s || '').match(/^(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)?\s*([+-]\d\d)?:?(\d\d)?/);
  if (!m) return NaN;
  const utc = Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5], +(m[6] || 0));
  const sign = m[7] ? (m[7][0] === '-' ? -1 : 1) : 1;
  const off = m[7] ? sign * (Math.abs(+m[7]) * 60 + +(m[8] || 0)) : 0;
  return utc - off * 60_000;
}

/**
 * Streams an XMLTV file and keeps channels plus programmes from 3 h ago to
 * 36 h ahead: { channels: [{id, names, icon}], programmes: {id: [[start, stop, title, desc]]} }
 * (times in seconds, descriptions ≤ 400 chars).
 */
export async function parseXmltv(stream, nowMs = Date.now()) {
  const from = nowMs - 3 * HOUR, to = nowMs + 36 * HOUR;
  const channels = [];
  const programmes = {};
  let buf = '';
  const flush = (final) => {
    for (;;) {
      const c = buf.indexOf('<channel'), p = buf.indexOf('<programme');
      const i = c < 0 ? p : p < 0 ? c : Math.min(c, p);
      if (i < 0) { buf = final ? '' : buf.slice(Math.max(0, buf.length - 16)); return; }
      const isChannel = i === c;
      const close = isChannel ? '</channel>' : '</programme>';
      const j = buf.indexOf(close, i);
      if (j < 0) {
        // Self-closing element (no children) or incomplete chunk.
        const end = buf.indexOf('>', i);
        if (end > 0 && buf[end - 1] === '/') { buf = buf.slice(end + 1); continue; }
        buf = buf.slice(i);
        return;
      }
      const el = buf.slice(i, j + close.length);
      buf = buf.slice(j + close.length);
      const head = el.slice(0, el.indexOf('>') + 1);
      if (isChannel) {
        const id = attr(head, 'id');
        if (!id) continue;
        const iconTag = el.match(/<icon\b[^>]*>/);
        channels.push({ id, names: [...new Set(texts(el, 'display-name').filter(Boolean))].slice(0, 4), icon: iconTag ? attr(iconTag[0], 'src') : null });
      } else {
        const start = xmltvTime(attr(head, 'start')), stop = xmltvTime(attr(head, 'stop'));
        const ch = attr(head, 'channel');
        if (!ch || !Number.isFinite(start) || !Number.isFinite(stop) || stop < from || start > to) continue;
        const title = texts(el, 'title')[0];
        if (!title) continue;
        const desc = texts(el, 'desc')[0] || null;
        (programmes[ch] ||= []).push([Math.round(start / 1000), Math.round(stop / 1000), title.slice(0, 200), desc ? desc.slice(0, 400) : null]);
      }
    }
  };
  stream.setEncoding('utf8');
  for await (const chunk of stream) {
    buf += chunk;
    flush(false);
    if (buf.length > 4_000_000) buf = '';   // broken file: never grow without bound
  }
  flush(true);
  for (const list of Object.values(programmes)) list.sort((a, b) => a[0] - b[0]);
  // Only channels that have programmes in the window.
  return { channels: channels.filter((c) => programmes[c.id]), programmes };
}
