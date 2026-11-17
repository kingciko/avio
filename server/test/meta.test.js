// TheSportsDB premium: TV channels per event and live scores.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { openDb } from '../src/db.js';
import { createMeta, metaConfig } from '../src/meta.js';

test('premium TheSportsDB: TV channels attached, live score applied, API-Sports game gets the channels', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'avio-meta-'));
  const db = openDb(dir);
  const kickoff = Date.now() - 20 * 60_000;
  const iso = new Date(kickoff).toISOString().slice(0, 19);
  const calls = [];
  const json = (v) => new Response(JSON.stringify(v), { status: 200, headers: { 'content-type': 'application/json' } });
  const fetchImpl = async (url, init) => {
    const u = String(url);
    calls.push(u);
    if (u.includes('api-sports.io')) {
      return json({ errors: [], response: [{ fixture: { id: 9, date: new Date(kickoff).toISOString(), status: { short: '1H', elapsed: 20 } },
        league: { name: 'Bundesliga', country: 'Germany' }, teams: { home: { name: 'Bayern München' }, away: { name: 'Borussia Dortmund' } },
        goals: { home: 1, away: 0 } }] });
    }
    if (u.includes('eventsday.php') && u.includes('s=Soccer')) {
      return json({ events: [{ idEvent: '500', strSport: 'Soccer', strHomeTeam: 'Bayern Munich', strAwayTeam: 'Dortmund',
        strLeague: 'German Bundesliga', strCountry: 'Germany', strTimestamp: iso, idHomeTeam: '133664', idAwayTeam: '133650', idLeague: '4331' }] });
    }
    if (u.includes('eventsday.php') && u.includes('s=Golf')) {
      return json({ events: [{ idEvent: '600', strSport: 'Golf', strEvent: 'RSM Classic', strLeague: 'PGA Tour', strTimestamp: iso, idLeague: '4425' }] });
    }
    if (u.includes('eventsday.php')) return json({ events: null });
    if (u.includes('lookupteam.php')) return json({ teams: [{ strBadge: 'https://r2.thesportsdb.com/team/' + new URL(u).searchParams.get('id') + '.png' }] });
    if (u.includes('lookupleague.php')) return json({ leagues: [{ strBadge: 'https://r2.thesportsdb.com/league/' + new URL(u).searchParams.get('id') + '.png' }] });
    if (u.includes('eventstv.php')) {
      return json({ tvevents: [
        { idEvent: '500', strChannel: 'Sky Sport Bundesliga 1', strCountry: 'Germany' },
        { idEvent: '500', strChannel: 'Sky Sport Bundesliga 1', strCountry: 'Germany' },
        { idEvent: '600', strChannel: 'Sky Sport Golf', strCountry: 'Germany' }
      ] });
    }
    if (u.includes('/v2/json/livescore/all')) {
      assert.equal(init.headers['X-API-KEY'], 'premiumkey');
      return json({ livescore: [{ idEvent: '600', strStatus: 'In Progress', strProgress: 'R2', intHomeScore: null }] });
    }
    throw new Error('unexpected ' + u);
  };
  const meta = createMeta(db, dir, { fetch: fetchImpl, sportsDbDelay: 0,
    config: { ...metaConfig({}), apiSportsKey: 'k', apiSportsSports: ['football'], countries: ['Germany'], sportsDbKey: 'premiumkey' } });
  await meta.refreshSports();
  // Premium asks TheSportsDB for football too (for the TV channels).
  assert.ok(calls.some((u) => u.includes('s=Soccer')));
  const { fixtures } = meta.sports();
  assert.equal(fixtures.length, 2);
  const game = fixtures.find((f) => f.sport === 'FOOTBALL');
  assert.equal(game.source, 'api-sports');
  assert.equal(game.score_home, 1);
  assert.deepEqual(game.tv, [{ channel: 'Sky Sport Bundesliga 1', country: 'Germany' }]);
  const golf = fixtures.find((f) => f.sport === 'GOLF');
  assert.equal(golf.status, 'live');
  assert.equal(golf.tv[0].channel, 'Sky Sport Golf');
  assert.equal(meta.status().sportsdb_premium, true);
  // Badges: API-Sports had none here, TheSportsDB's looked-up ones are used; golf gets its tour logo.
  assert.equal(game.home_logo, 'https://r2.thesportsdb.com/team/133664.png');
  assert.equal(golf.league_logo, 'https://r2.thesportsdb.com/league/4425.png');
  assert.ok(!('_ids' in game) && !('_ids' in golf));
  // Looked up once only.
  const lookups = calls.filter((u) => u.includes('lookupteam')).length;
  await meta.refreshSports();
  assert.equal(calls.filter((u) => u.includes('lookupteam')).length, lookups);
  rmSync(dir, { recursive: true, force: true });
});

test('unfinished orders are removed after 24 h, failed/expired after 7 days, paid ones stay', async () => {
  const { cleanupOrders } = await import('../src/shop.js');
  const dir = mkdtempSync(join(tmpdir(), 'avio-orders-'));
  const db = openDb(dir);
  const now = Date.now(), h = 3_600_000;
  const add = (id, status, age) => db.prepare(`INSERT INTO orders(session_id, device_id, plan, amount, currency, status, created_at)
    VALUES(?, 'AAAA-BBBB-CCCC', 'year', 1499, 'eur', ?, ?)`).run(id, status, now - age);
  add('o_new', 'open', 2 * h); add('o_old', 'open', 25 * h); add('p_old', 'pending', 5 * 24 * h);
  add('e_new', 'expired', 3 * 24 * h); add('e_old', 'expired', 8 * 24 * h); add('f_old', 'failed', 9 * 24 * h); add('paid', 'paid', 400 * 24 * h);
  assert.equal(cleanupOrders(db, now), 3);
  const left = db.prepare('SELECT session_id FROM orders ORDER BY session_id').all().map((r) => r.session_id);
  assert.deepEqual(left, ['e_new', 'o_new', 'p_old', 'paid']);
  rmSync(dir, { recursive: true, force: true });
});
