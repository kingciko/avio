import test from 'node:test';
import assert from 'node:assert/strict';
import { createEspn, compactEvent, compactStandings } from '../src/espn.js';

const scoreboard = { events: [{
  id: '401', date: '2026-12-19T14:30Z', name: 'Bayern at Dortmund',
  status: { displayClock: "67'", period: 2, type: { state: 'in', shortDetail: "67'" } },
  competitions: [{ venue: { fullName: 'Signal Iduna Park' }, broadcasts: [{ names: ['Sky'] }], competitors: [
    { homeAway: 'home', score: '1', team: { id: '1', displayName: 'Borussia Dortmund', abbreviation: 'BVB', logo: 'l1', color: 'fde100' } },
    { homeAway: 'away', score: '2', team: { id: '2', displayName: 'Bayern Munich', abbreviation: 'FCB', logo: 'l2' } }
  ] }]
}] };

test('scoreboard event is cut down to the app shape', () => {
  const e = compactEvent(scoreboard.events[0], 'soccer/ger.1');
  assert.equal(e.state, 'in');
  assert.equal(e.leagueName, 'Bundesliga');
  assert.equal(e.home.name, 'Borussia Dortmund');
  assert.equal(e.home.color, '#fde100');
  assert.equal(e.away.score, '2');
  assert.deepEqual(e.tv, ['Sky']);
});

test('day merges leagues, caches, and rejects bad input', async () => {
  let calls = 0;
  const fetchImpl = async (url) => { calls++; return { ok: true, json: async () => (url.includes('ger.1') ? scoreboard : { events: [] }) }; };
  const espn = createEspn({ fetchImpl });
  const d = await espn.day('20261219', ['soccer/ger.1', 'soccer/eng.1', 'bad slug!']);
  assert.equal(d.events.length, 1);
  assert.equal(calls, 2);
  await espn.day('20261219', ['soccer/ger.1']);
  assert.equal(calls, 2, 'served from cache');
  await assert.rejects(espn.day('2026-12-19', []), /bad_date/);
  await assert.rejects(espn.game('soccer/ger.1', 'x'), /bad_event/);
});

test('standings rows', () => {
  const t = compactStandings({ children: [{ name: 'Bundesliga', standings: { entries: [
    { team: { id: '2', displayName: 'Bayern', logos: [{ href: 'x' }] }, stats: [{ name: 'rank', value: 1 }, { name: 'points', displayValue: '40' }, { name: 'gamesPlayed', value: 15 }] }
  ] } }] }, 'soccer/ger.1');
  assert.equal(t.groups[0].rows[0].points, '40');
  assert.equal(t.groups[0].rows[0].rank, 1);
});
