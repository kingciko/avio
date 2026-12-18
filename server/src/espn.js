// Sports hub data from ESPN's public site API, fetched and cached on the server so the
// app never talks to ESPN itself (the source can be swapped here without an app update).
// Responses are cut down to what the app shows, which keeps them small for weak TV boxes.

const SITE = 'https://site.api.espn.com/apis/site/v2/sports/';
const STANDINGS = 'https://site.api.espn.com/apis/v2/sports/';

/** Curated leagues: slug (sport/league), display name, sport key used by the app. */
export const LEAGUES = [
  // Football (soccer)
  ['soccer/ger.1', 'Bundesliga', 'football'], ['soccer/ger.2', '2. Bundesliga', 'football'],
  ['soccer/ger.dfb_pokal', 'DFB-Pokal', 'football'], ['soccer/eng.1', 'Premier League', 'football'],
  ['soccer/eng.2', 'Championship', 'football'], ['soccer/eng.fa', 'FA Cup', 'football'],
  ['soccer/esp.1', 'LaLiga', 'football'], ['soccer/ita.1', 'Serie A', 'football'],
  ['soccer/fra.1', 'Ligue 1', 'football'], ['soccer/tur.1', 'Süper Lig', 'football'],
  ['soccer/ned.1', 'Eredivisie', 'football'], ['soccer/por.1', 'Liga Portugal', 'football'],
  ['soccer/aut.1', 'Österr. Bundesliga', 'football'], ['soccer/sui.1', 'Super League (CH)', 'football'],
  ['soccer/sco.1', 'Scottish Premiership', 'football'], ['soccer/bel.1', 'Pro League (BE)', 'football'],
  ['soccer/gre.1', 'Super League (GR)', 'football'], ['soccer/pol.1', 'Ekstraklasa', 'football'],
  ['soccer/uefa.champions', 'Champions League', 'football'], ['soccer/uefa.europa', 'Europa League', 'football'],
  ['soccer/uefa.europa.conf', 'Conference League', 'football'], ['soccer/uefa.nations', 'Nations League', 'football'],
  ['soccer/fifa.world', 'WM', 'football'], ['soccer/uefa.euro', 'EM', 'football'],
  ['soccer/fifa.worldq.uefa', 'WM-Quali Europa', 'football'], ['soccer/usa.1', 'MLS', 'football'],
  // Basketball
  ['basketball/nba', 'NBA', 'basketball'], ['basketball/wnba', 'WNBA', 'basketball'],
  ['basketball/mens-college-basketball', 'NCAA Basketball', 'basketball'],
  // American football
  ['football/nfl', 'NFL', 'american_football'], ['football/college-football', 'NCAA Football', 'american_football'],
  // Ice hockey, baseball
  ['hockey/nhl', 'NHL', 'hockey'], ['baseball/mlb', 'MLB', 'baseball'],
  // Motorsport, combat, tennis, golf
  ['racing/f1', 'Formel 1', 'motorsport'], ['racing/irl', 'IndyCar', 'motorsport'],
  ['racing/nascar-premier', 'NASCAR', 'motorsport'], ['mma/ufc', 'UFC', 'combat'],
  ['tennis/atp', 'ATP', 'tennis'], ['tennis/wta', 'WTA', 'tennis'], ['golf/pga', 'PGA Tour', 'golf']
];
const LEAGUE_BY_SLUG = new Map(LEAGUES.map(([slug, name, sport]) => [slug, { slug, name, sport }]));

const SLUG_RE = /^[a-z]+\/[a-z0-9._-]{2,40}$/;

function str(v) { return v == null ? null : String(v); }
function num(v) { const n = Number(v); return Number.isFinite(n) ? n : null; }

function side(c) {
  if (!c) return null;
  const t = c.team || {};
  const a = c.athlete || {};
  return {
    id: str(t.id ?? a.id ?? c.id),
    name: t.displayName || a.displayName || c.displayName || '',
    short: t.shortDisplayName || a.shortName || t.displayName || a.displayName || '',
    abbr: t.abbreviation || null,
    logo: t.logo || t.logos?.[0]?.href || a.flag?.href || null,
    color: t.color ? '#' + t.color : null,
    score: c.score != null ? str(typeof c.score === 'object' ? c.score.displayValue ?? c.score.value : c.score) : null,
    winner: c.winner === true,
    periods: Array.isArray(c.linescores) ? c.linescores.map((l) => str(l.displayValue ?? l.value)).slice(0, 12) : []
  };
}

/** One scoreboard event in the app's shape. */
export function compactEvent(e, slug) {
  const comp = e.competitions?.[e.competitions.length > 1 ? e.competitions.length - 1 : 0] || {};
  const status = e.status || comp.status || {};
  const type = status.type || {};
  const cs = Array.isArray(comp.competitors) ? comp.competitors : [];
  const home = cs.find((c) => c.homeAway === 'home') || cs[0];
  const away = cs.find((c) => c.homeAway === 'away') || cs[1];
  const league = LEAGUE_BY_SLUG.get(slug);
  const broadcasts = []
    .concat(...(comp.broadcasts || []).map((b) => b.names || []))
    .concat((comp.geoBroadcasts || []).map((b) => b.media?.shortName).filter(Boolean));
  return {
    id: str(e.id),
    league: slug,
    leagueName: league?.name || null,
    sport: league?.sport || slug.split('/')[0],
    name: e.name || e.shortName || '',
    start: Date.parse(e.date || comp.date) || 0,
    state: type.state || 'pre', // pre | in | post
    detail: type.shortDetail || type.detail || type.description || '',
    clock: status.displayClock || null,
    period: num(status.period),
    // Two sides for team sports; for races, tournaments and fight cards only the event name.
    home: cs.length === 2 ? side(home) : null,
    away: cs.length === 2 ? side(away) : null,
    venue: comp.venue?.fullName || null,
    note: comp.notes?.[0]?.headline || null,
    tv: [...new Set(broadcasts)].slice(0, 6)
  };
}

function statsOf(team) {
  return (team.statistics || []).slice(0, 18).map((s) => ({
    name: s.label || s.name || '', value: str(s.displayValue ?? s.value)
  })).filter((s) => s.name && s.value != null);
}

/** Game page: header, events as they happened, team stats, line-ups and leaders. */
export function compactSummary(j, slug, id) {
  const hc = j.header?.competitions?.[0] || {};
  const cs = hc.competitors || [];
  const status = hc.status || {};
  const teamName = new Map(cs.map((c) => [str(c.team?.id ?? c.id), c.team?.displayName || '']));
  const events = [];
  for (const k of j.keyEvents || []) {
    events.push({
      minute: k.clock?.displayValue || null, type: k.type?.text || k.type?.type || '',
      text: k.shortText || k.text || '', team: teamName.get(str(k.team?.id)) || null,
      player: k.participants?.[0]?.athlete?.displayName || null, scoring: k.scoringPlay === true
    });
  }
  if (!events.length) {
    for (const p of j.scoringPlays || []) {
      events.push({
        minute: [p.period?.number ? 'P' + p.period.number : null, p.clock?.displayValue].filter(Boolean).join(' ') || null,
        type: p.type?.text || '', text: p.text || '', team: p.team?.displayName || teamName.get(str(p.team?.id)) || null,
        player: null, scoring: true
      });
    }
  }
  const lineups = (j.rosters || []).map((r) => ({
    team: r.team?.displayName || '', formation: r.formation || null,
    players: (r.roster || []).slice(0, 26).map((p) => ({
      name: p.athlete?.displayName || '', number: str(p.jersey), pos: p.position?.abbreviation || null, starter: p.starter === true,
      subbedIn: p.subbedIn === true, subbedOut: p.subbedOut === true
    }))
  })).filter((r) => r.players.length);
  const leaders = (j.leaders || []).map((t) => ({
    team: t.team?.displayName || '',
    items: (t.leaders || []).slice(0, 4).map((l) => ({
      title: l.displayName || l.name || '', name: l.leaders?.[0]?.athlete?.displayName || '', value: l.leaders?.[0]?.displayValue || ''
    })).filter((l) => l.name)
  })).filter((t) => t.items.length);
  return {
    id: str(id), league: slug,
    event: compactEvent({ id, date: hc.date, status, competitions: [hc], name: j.header?.gameNote || '' }, slug),
    events: events.slice(-80),
    stats: (j.boxscore?.teams || []).map((t) => ({ team: t.team?.displayName || '', items: statsOf(t) })).filter((t) => t.items.length),
    lineups,
    leaders
  };
}

function statValue(entry, ...names) {
  for (const n of names) {
    const s = (entry.stats || []).find((x) => x.name === n || x.type === n || x.abbreviation === n);
    if (s) return str(s.displayValue ?? s.value);
  }
  return null;
}

/** League table(s). */
export function compactStandings(j, slug) {
  const groups = Array.isArray(j.children) && j.children.length ? j.children : [j];
  return {
    league: slug,
    groups: groups.map((g) => ({
      name: g.name || g.abbreviation || '',
      rows: (g.standings?.entries || []).map((e, i) => ({
        rank: num(statValue(e, 'rank')) ?? i + 1,
        team: e.team?.displayName || '', abbr: e.team?.abbreviation || null, id: str(e.team?.id),
        logo: e.team?.logos?.[0]?.href || null,
        played: statValue(e, 'gamesPlayed'), won: statValue(e, 'wins'), drawn: statValue(e, 'ties'),
        lost: statValue(e, 'losses'), diff: statValue(e, 'pointDifferential', 'differential'),
        points: statValue(e, 'points'), pct: statValue(e, 'winPercent'),
        note: e.note?.description || null, noteColor: e.note?.color || null
      }))
    })).filter((g) => g.rows.length)
  };
}

export function compactTeams(j, slug) {
  const teams = j.sports?.[0]?.leagues?.[0]?.teams || [];
  return {
    league: slug,
    teams: teams.map(({ team: t }) => ({
      id: str(t.id), name: t.displayName || '', short: t.shortDisplayName || t.displayName || '',
      abbr: t.abbreviation || null, logo: t.logos?.[0]?.href || null, color: t.color ? '#' + t.color : null
    }))
  };
}

export function createEspn({ fetchImpl = globalThis.fetch, now = () => Date.now() } = {}) {
  const cache = new Map();
  const inflight = new Map();

  async function cached(key, ttlMs, load) {
    const hit = cache.get(key);
    if (hit && now() - hit.t < ttlMs(hit.data)) return hit.data;
    if (inflight.has(key)) return inflight.get(key);
    const p = (async () => {
      try {
        const data = await load();
        cache.set(key, { t: now(), data });
        if (cache.size > 2000) cache.delete(cache.keys().next().value);
        return data;
      } catch (err) {
        if (hit) return hit.data; // stale beats nothing
        throw err;
      } finally { inflight.delete(key); }
    })();
    inflight.set(key, p);
    return p;
  }

  async function getJson(url) {
    const res = await fetchImpl(url, { headers: { Accept: 'application/json' }, signal: AbortSignal.timeout(15_000) });
    if (!res.ok) { const e = new Error(`HTTP ${res.status}`); e.status = res.status; throw e; }
    return res.json();
  }

  function checkSlug(slug) {
    if (typeof slug !== 'string' || !SLUG_RE.test(slug)) { const e = new Error('bad_league'); e.status = 400; throw e; }
    return slug;
  }

  /** All events of one day (YYYYMMDD) in the given leagues. */
  async function day(date, leagues) {
    if (!/^\d{8}$/.test(String(date))) { const e = new Error('bad_date'); e.status = 400; throw e; }
    const slugs = [...new Set((Array.isArray(leagues) ? leagues : []).map(String))].filter((s) => SLUG_RE.test(s)).slice(0, 60);
    const results = await Promise.all(slugs.map((slug) => cached(`day:${slug}:${date}`,
      (d) => (d.some((e) => e.state === 'in') ? 30_000 : d.some((e) => e.state === 'pre' && e.start - now() < 3_600_000) ? 60_000 : 10 * 60_000),
      async () => {
        const j = await getJson(`${SITE}${slug}/scoreboard?dates=${date}&limit=200`);
        return (j.events || []).map((e) => compactEvent(e, slug));
      }).catch(() => [])));
    return { date: String(date), events: results.flat().sort((a, b) => a.start - b.start) };
  }

  async function game(slug, id) {
    checkSlug(slug);
    if (!/^\d{1,14}$/.test(String(id))) { const e = new Error('bad_event'); e.status = 400; throw e; }
    return cached(`game:${slug}:${id}`, (d) => (d.event?.state === 'in' ? 20_000 : d.event?.state === 'post' ? 30 * 60_000 : 120_000),
      async () => compactSummary(await getJson(`${SITE}${slug}/summary?event=${id}`), slug, id));
  }

  async function standings(slug) {
    checkSlug(slug);
    return cached(`table:${slug}`, () => 30 * 60_000,
      async () => compactStandings(await getJson(`${STANDINGS}${slug}/standings`), slug));
  }

  async function teams(slug) {
    checkSlug(slug);
    return cached(`teams:${slug}`, () => 24 * 3_600_000,
      async () => compactTeams(await getJson(`${SITE}${slug}/teams`), slug));
  }

  function leagues() {
    return { leagues: LEAGUES.map(([slug, name, sport]) => ({ slug, name, sport })) };
  }

  return { day, game, standings, teams, leagues };
}
