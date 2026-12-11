// AVIO admin panel. All data is inserted with textContent (no HTML from the server).
const $ = (id) => document.getElementById(id);

const PLAN = { month: 'Monat', year: 'Jahr', lifetime: 'Lifetime', days: 'Tage' };
const STATE = {
  unused: 'Unbenutzt', active: 'Aktiv', expired: 'Abgelaufen', revoked: 'Gesperrt',
  trial: 'Testphase', blocked: 'Gesperrt'
};
const EVENT = {
  device_new: 'Neues Gerät', activate: 'Aktivierung', login: 'Anmeldung', login_failed: 'Anmeldung fehlgeschlagen',
  password_changed: 'Passwort geändert', licenses_created: 'Lizenzen erstellt', license_revoke: 'Lizenz gesperrt',
  license_restore: 'Lizenz entsperrt', license_extend: 'Lizenz verlängert', license_edit: 'Lizenz bearbeitet',
  license_deleted: 'Lizenz gelöscht', device_block: 'Gerät gesperrt', device_unblock: 'Gerät entsperrt',
  device_unbind: 'Lizenz vom Gerät gelöst', device_trial: 'Testphase gesetzt', device_note: 'Notiz geändert',
  device_reset_secret: 'Gerät freigegeben (Neuinstallation)', device_reclaimed: 'Gerät neu verknüpft',
  device_deleted: 'Gerät gelöscht', settings_changed: 'Einstellungen geändert', orders_cleaned: 'Offene Bestellungen gelöscht',
  portal_login: 'Kundenportal: Anmeldung', portal_locked: 'Kundenportal: gesperrt (zu viele Fehlversuche)',
  portal_send: 'Kundenportal: an Gerät gesendet', inbox_delivered: 'Vom Gerät abgeholt',
  order_started: 'Bestellung begonnen', order_paid: 'Zahlung eingegangen', order_failed: 'Zahlung fehlgeschlagen',
  order_mismatch: 'Zahlung: Betrag passt nicht', order_unknown: 'Zahlung zu unbekannter Bestellung',
  order_activation_failed: 'Bezahlt, aber Aktivierung fehlgeschlagen',
  order_refunded: 'Erstattet – Lizenz gesperrt', order_disputed: 'Rückbuchung – Lizenz gesperrt',
  device_grant: 'Lizenz vom Admin vergeben', device_message: 'Nachricht an Gerät geändert'
};
const ERRORS = {
  login_failed: 'Benutzer oder Passwort falsch.', too_many_requests: 'Zu viele Versuche – bitte kurz warten.',
  wrong_password: 'Das aktuelle Passwort stimmt nicht.', password_too_short: 'Das neue Passwort ist zu kurz.',
  bad_days: 'Ungültige Anzahl Tage.', bad_url: 'Die Shop-Adresse muss mit https:// beginnen.',
  lifetime: 'Lifetime-Lizenzen laufen ohnehin unbegrenzt.', bad_plan: 'Ungültige Laufzeit.',
  bad_price: 'Ungültiger Preis (z. B. 14.99).', bad_currency: 'Währung als 3 Buchstaben, z. B. eur.',
  bad_code: 'Der Code sieht so aus: AVIO-XXXX-XXXX-XXXX.', invalid_code: 'Diesen Code gibt es nicht oder er ist gesperrt.',
  code_expired: 'Dieser Code ist abgelaufen.', code_in_use: 'Dieser Code ist schon auf der maximalen Anzahl an Geräten.',
  device_blocked: 'Das Gerät ist gesperrt – erst entsperren.'
};

// ---------- helpers

async function api(path, options = {}) {
  const res = await fetch('/api/admin/' + path, {
    method: options.method || 'GET',
    headers: { 'X-Avio': '1', ...(options.body ? { 'Content-Type': 'application/json' } : {}) },
    body: options.body ? JSON.stringify(options.body) : undefined,
    credentials: 'same-origin'
  });
  const body = await res.json().catch(() => ({}));
  if (res.status === 401 && path !== 'login') { showLogin(); throw new Error('login_required'); }
  if (!res.ok) throw new Error(body.error || 'server_error');
  return body;
}

function el(tag, attrs = {}, ...children) {
  const node = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (k === 'class') node.className = v;
    else if (k.startsWith('on')) node.addEventListener(k.slice(2), v);
    else if (v != null) node.setAttribute(k, v);
  }
  for (const c of children.flat()) if (c != null) node.append(c instanceof Node ? c : document.createTextNode(String(c)));
  return node;
}

const fmtDate = (ms) => (ms ? new Date(ms).toLocaleDateString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric' }) : '–');
const fmtTime = (ms) => (ms ? new Date(ms).toLocaleString('de-DE', { day: '2-digit', month: '2-digit', year: '2-digit', hour: '2-digit', minute: '2-digit' }) : '–');
function ago(ms) {
  if (!ms) return '–';
  const m = Math.round((Date.now() - ms) / 60000);
  if (m < 2) return 'gerade eben';
  if (m < 60) return `vor ${m} Min.`;
  const h = Math.round(m / 60);
  if (h < 48) return `vor ${h} Std.`;
  return `vor ${Math.round(h / 24)} Tagen`;
}
const badge = (state) => el('span', { class: 'badge ' + state }, STATE[state] || state);

function toast(text) {
  const t = el('div', { class: 'toast', role: 'status' }, text);
  document.body.append(t);
  setTimeout(() => t.remove(), 2600);
}
function fail(e) { if (e.message !== 'login_required') toast(ERRORS[e.message] || 'Fehler: ' + e.message); }

async function copy(text) {
  try { await navigator.clipboard.writeText(text); toast('Kopiert: ' + (text.length > 40 ? text.slice(0, 40) + '…' : text)); }
  catch { toast('Kopieren nicht möglich'); }
}

/** Small input dialog; resolves with the entered text or null. */
function ask(title, label, value = '', type = 'text') {
  return new Promise((resolve) => {
    const dlg = $('ask');
    $('askTitle').textContent = title;
    $('askLabel').textContent = label;
    const input = $('askInput');
    input.type = type;
    input.value = value;
    dlg.onclose = () => resolve(dlg.returnValue === 'ok' ? input.value : null);
    dlg.returnValue = '';
    dlg.showModal();
    input.focus();
    input.select();
  });
}
const confirmAction = (text) => window.confirm(text);

/** Opens the action menu for one row. items: [label, handler, danger?] (null entries are skipped). */
function menu(title, items) {
  const dlg = $('menu');
  $('menuTitle').textContent = title;
  $('menuList').replaceChildren(...items.filter(Boolean).map(([label, run, danger]) =>
    el('button', { class: 'btn' + (danger ? ' danger' : ''), type: 'button', onclick: () => { dlg.close(); run(); } }, label)));
  dlg.showModal();
}
$('menuClose').addEventListener('click', () => $('menu').close());
const menuButton = (title, items) =>
  el('button', { class: 'btn small', title: 'Aktionen', 'aria-label': 'Aktionen', onclick: () => menu(title, items) }, 'Aktionen');

function debounce(fn, ms = 300) { let t; return (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); }; }

// ---------- login / navigation

function showLogin() { $('panel').hidden = true; $('login').hidden = false; $('lu').focus(); }
function showPanel(user) { $('login').hidden = true; $('panel').hidden = false; $('who').textContent = user; openTab(location.hash.slice(1) || 'overview'); }

$('loginForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  $('loginError').hidden = true;
  try {
    const r = await api('login', { method: 'POST', body: { username: $('lu').value, password: $('lp').value } });
    $('lp').value = '';
    showPanel(r.username);
  } catch (err) {
    $('loginError').textContent = ERRORS[err.message] || 'Anmeldung nicht möglich.';
    $('loginError').hidden = false;
  }
});

$('logout').addEventListener('click', async (e) => {
  e.preventDefault();
  await api('logout', { method: 'POST' }).catch(() => {});
  showLogin();
});

const loaders = {};
function openTab(name) {
  if (!document.querySelector(`[data-view="${name}"]`)) name = 'overview';
  document.querySelectorAll('[data-view]').forEach((v) => { v.hidden = v.dataset.view !== name; });
  document.querySelectorAll('#tabs button').forEach((b) => b.classList.toggle('on', b.dataset.tab === name));
  history.replaceState(null, '', '#' + name);
  loaders[name]?.();
}
document.querySelectorAll('#tabs button').forEach((b) => b.addEventListener('click', () => openTab(b.dataset.tab)));

// ---------- overview

loaders.overview = async () => {
  try {
    const s = await api('stats');
    const kpi = (value, label) => el('div', { class: 'card' }, el('div', { class: 'kpi' }, value), el('div', { class: 'kpi-label' }, label));
    $('kpis').replaceChildren(
      kpi(s.devices.devices, 'Geräte gesamt'),
      kpi(s.devices.active, 'Aktive Lizenzen auf Geräten'),
      kpi(s.devices.trial, 'In der Testphase'),
      kpi(s.devices.seen24h, 'Online in den letzten 24 Std.'),
      kpi(s.licenses.unused, 'Unbenutzte Codes'),
      kpi(s.devices.expired, 'Abgelaufen'),
      kpi(s.reports, 'Fehlerberichte (7 Tage)')
    );
    // Width via CSSOM (the page's CSP allows no inline style attributes).
    const fill = (part) => { const f = el('span', { class: 'bar-fill' }); f.style.width = Math.round(part * 100) + '%'; return f; };
    const bars = (rows) => {
      const max = Math.max(1, ...rows.map((r) => r.n));
      return rows.length ? rows.map((r) => el('div', { class: 'bar-row' },
        el('span', { class: 'bar-name' }, r.name),
        el('span', { class: 'bar' }, fill(r.n / max)),
        el('span', { class: 'bar-n' }, r.n))) : [el('p', { class: 'muted' }, 'Noch keine Daten.')];
    };
    $('statVersions').replaceChildren(...bars(s.versions || []));
    $('statAndroid').replaceChildren(...bars((s.android || []).map((r) => ({ ...r, name: androidName(r.name) }))));
    $('recent').replaceChildren(...s.recent.map(eventRow));
  } catch (e) { fail(e); }
};

/** "28" -> "Android 9 (API 28)". */
const ANDROID = { 24: '7.0', 25: '7.1', 26: '8.0', 27: '8.1', 28: '9', 29: '10', 30: '11', 31: '12', 32: '12L', 33: '13', 34: '14', 35: '15', 36: '16', 37: '17' };
function androidName(sdk) {
  if (!sdk || sdk === '?') return 'unbekannt (ältere App)';
  return ANDROID[sdk] ? `Android ${ANDROID[sdk]} (API ${sdk})` : `API ${sdk}`;
}

function eventRow(ev) {
  return el('tr', {}, el('td', {}, fmtTime(ev.at)), el('td', { class: 'log-kind' }, EVENT[ev.kind] || ev.kind),
    el('td', { class: 'wrap-text mono' }, ev.detail || ''));
}

// ---------- licences

$('nlPlan').addEventListener('change', () => { $('nlDaysField').hidden = $('nlPlan').value !== 'days'; });

$('newLicense').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    const r = await api('licenses', { method: 'POST', body: {
      plan: $('nlPlan').value, days: $('nlDays').value, count: $('nlCount').value,
      max_devices: $('nlDevices').value, customer: $('nlCustomer').value, note: $('nlNote').value
    } });
    $('newCodesList').replaceChildren(...r.codes.map((c) => el('div', { class: 'copy', title: 'Kopieren', onclick: () => copy(c) }, c)));
    $('newCodes').hidden = false;
    $('copyAll').onclick = () => copy(r.codes.join('\n'));
    toast(r.codes.length === 1 ? 'Lizenz erstellt' : `${r.codes.length} Lizenzen erstellt`);
    loaders.licenses();
  } catch (err) { fail(err); }
});

function planText(l) {
  if (l.plan === 'lifetime') return 'Lifetime';
  if (l.plan === 'days') return `${l.duration_days} Tage`;
  return PLAN[l.plan] || l.plan;
}

loaders.licenses = async () => {
  try {
    const q = new URLSearchParams({ q: $('lq').value, state: $('lstate').value });
    const rows = await api('licenses?' + q);
    $('licenseRows').replaceChildren(...(rows.length ? rows.map(licenseRow)
      : [el('tr', {}, el('td', { colspan: 8, class: 'muted' }, 'Keine Lizenzen gefunden.'))]));
  } catch (e) { fail(e); }
};
$('lq').addEventListener('input', debounce(() => loaders.licenses()));
$('lstate').addEventListener('change', () => loaders.licenses());

function licenseRow(l) {
  const act = async (body, question) => {
    if (question && !confirmAction(question)) return;
    try { await api('licenses/' + l.id, { method: 'PATCH', body }); loaders.licenses(); } catch (e) { fail(e); }
  };
  const items = [
    l.plan !== 'lifetime' ? ['Verlängern …', async () => {
      const days = await ask('Lizenz verlängern', `Wie viele Tage für ${l.code}?`, '30', 'number');
      if (days) act({ action: 'extend', days });
    }] : null,
    ['Bearbeiten …', async () => {
      const customer = await ask('Kunde', 'Kunde (Name, E-Mail …)', l.customer || '');
      if (customer === null) return;
      const note = await ask('Notiz', 'Notiz', l.note || '');
      if (note === null) return;
      const max = await ask('Geräte', 'Wie viele Geräte dürfen diesen Code nutzen?', String(l.max_devices), 'number');
      if (max === null) return;
      act({ action: 'edit', customer, note, max_devices: max });
    }],
    ['Code kopieren', () => copy(l.code)],
    l.revoked
      ? ['Entsperren', () => act({ action: 'restore' })]
      : ['Sperren', () => act({ action: 'revoke' }, `${l.code} sperren? Geräte mit diesem Code verlieren den Zugang.`), true],
    ['Löschen', async () => {
      if (!confirmAction(`${l.code} endgültig löschen?`)) return;
      try { await api('licenses/' + l.id, { method: 'DELETE' }); loaders.licenses(); } catch (e) { fail(e); }
    }, true]
  ];

  const devices = l.devices.length
    ? l.devices.map((d) => el('div', { class: 'mono' }, d.device_id, el('small', {}, ' ' + (d.model || ''))))
    : [el('span', { class: 'muted' }, '–')];
  return el('tr', {},
    el('td', { class: 'mono' }, el('span', { class: 'copy', title: 'Kopieren', onclick: () => copy(l.code) }, l.code)),
    el('td', {}, badge(l.state)),
    el('td', {}, planText(l)),
    el('td', {}, l.state === 'unused' ? 'ab Aktivierung' : l.expires_at ? fmtDate(l.expires_at) : 'unbegrenzt'),
    el('td', {}, el('div', { class: 'muted' }, `${l.devices.length} / ${l.max_devices}`), devices),
    el('td', { class: 'wrap-text' }, l.customer || '', l.note ? el('div', { class: 'muted' }, l.note) : null),
    el('td', {}, fmtDate(l.created_at)),
    el('td', { class: 'actions' }, menuButton(l.code, items))
  );
}

// ---------- devices

loaders.devices = async () => {
  try {
    const q = new URLSearchParams({ q: $('dq').value, state: $('dstate').value });
    const rows = await api('devices?' + q);
    $('deviceRows').replaceChildren(...(rows.length ? rows.map(deviceRow)
      : [el('tr', {}, el('td', { colspan: 10, class: 'muted' }, 'Keine Geräte gefunden.'))]));
  } catch (e) { fail(e); }
};
$('dq').addEventListener('input', debounce(() => loaders.devices()));
$('dstate').addEventListener('change', () => loaders.devices());

/** "Berlin, Deutschland" from a geo record. */
const placeOf = (g) => (g ? [g.city || g.region, g.country].filter(Boolean).join(', ') : '');
const flagOf = (code) => (code && /^[A-Z]{2}$/.test(code) ? String.fromCodePoint(...[...code].map((c) => 0x1f1a5 + c.charCodeAt(0))) + ' ' : '');

/** Last IP with provider and place; click opens the history. */
function ipCell(ip, geo, open) {
  if (!ip) return '–';
  return el('div', { class: 'ip-cell' },
    el('span', { class: 'mono copy', title: 'IP-Verlauf', onclick: open }, ip),
    geo?.isp ? el('div', { class: 'small' }, geo.isp) : null,
    geo ? el('div', { class: 'small muted' }, flagOf(geo.country_code) + placeOf(geo)) : null);
}

async function showIps(d) {
  try {
    const rows = await api('devices/' + d.id + '/ips');
    $('ipsTitle').textContent = 'IP-Verlauf · ' + d.device_id;
    $('ipsRows').replaceChildren(...(rows.length ? rows.map((r) => el('tr', {},
      el('td', { class: 'mono' }, el('span', { class: 'copy', title: 'Kopieren', onclick: () => copy(r.ip) }, r.ip)),
      el('td', {}, r.geo?.isp ? r.geo.isp + (r.geo.asn ? ` (AS${r.geo.asn})` : '') : '–'),
      el('td', {}, r.geo ? flagOf(r.geo.country_code) + placeOf(r.geo) : '–'),
      el('td', { title: fmtTime(r.last_at) }, ago(r.last_at)),
      el('td', {}, fmtTime(r.first_at)),
      el('td', {}, String(r.hits))
    )) : [el('tr', {}, el('td', { colspan: 6, class: 'muted' }, 'Noch keine Adressen gespeichert.'))]));
    $('ips').showModal();
  } catch (e) { fail(e); }
}
$('ipsClose').addEventListener('click', () => $('ips').close());

function deviceRow(d) {
  const act = async (body, question) => {
    if (question && !confirmAction(question)) return;
    try { await api('devices/' + d.id, { method: 'PATCH', body }); loaders.devices(); } catch (e) { fail(e); }
  };
  const grant = (plan, label) => [label, async () => {
    let days;
    if (plan === 'days') {
      days = await ask('Lizenz vergeben', `Wie viele Tage für ${d.device_id}?`, '30', 'number');
      if (!days) return;
    } else if (!confirmAction(`${d.device_id} eine neue Lizenz „${label.replace('Lizenz vergeben: ', '')}“ geben?`)) return;
    try {
      const r = await api('devices/' + d.id, { method: 'PATCH', body: { action: 'grant', plan, days } });
      toast('Lizenz vergeben: ' + r.code);
      loaders.devices();
    } catch (e) { fail(e); }
  }];
  const items = [
    d.last_ip ? ['IP-Verlauf anzeigen', () => showIps(d)] : null,
    grant('month', 'Lizenz vergeben: 1 Monat'),
    grant('year', 'Lizenz vergeben: 1 Jahr'),
    grant('lifetime', 'Lizenz vergeben: Lifetime'),
    grant('days', 'Lizenz vergeben: eigene Tage …'),
    ['Vorhandenen Code zuweisen …', async () => {
      const code = await ask('Code zuweisen', `Lizenzcode für ${d.device_id}`, 'AVIO-');
      if (!code) return;
      try {
        const r = await api('devices/' + d.id, { method: 'PATCH', body: { action: 'assign', code } });
        toast('Zugewiesen: ' + r.code);
        loaders.devices();
      } catch (e) { fail(e); }
    }],
    ['Testphase setzen …', async () => {
      const days = await ask('Testphase', `Testphase für ${d.device_id} ab heute – wie viele Tage? (0 = beenden)`, '7', 'number');
      if (days !== null) act({ action: 'trial', days });
    }],
    ['Notiz …', async () => {
      const note = await ask('Notiz', `Notiz zu ${d.device_id}`, d.note || '');
      if (note !== null) act({ action: 'note', note });
    }],
    ['Nachricht an dieses Gerät …', async () => {
      const message = await ask('Nachricht an Gerät', `Banner in der App auf ${d.device_id} (leer = wieder die Nachricht an alle)`, d.message || '');
      if (message !== null) act({ action: 'message', message });
    }],
    d.license_code ? ['Lizenz vom Gerät lösen', () => act({ action: 'unbind' },
      `Lizenz ${d.license_code} von ${d.device_id} lösen? Der Code wird für ein anderes Gerät frei.`)] : null,
    ['Für Neuinstallation freigeben', () => act({ action: 'reset_secret' },
      `${d.device_id} freigeben? Das nächste Gerät, das sich mit dieser ID meldet, übernimmt sie (z. B. nach Neuinstallation der App).`)],
    d.blocked
      ? ['Entsperren', () => act({ action: 'unblock' })]
      : ['Sperren', () => act({ action: 'block' }, `${d.device_id} sperren?`), true],
    ['Löschen', async () => {
      if (!confirmAction(`${d.device_id} löschen? Startet die App erneut, beginnt eine neue Testphase.`)) return;
      try { await api('devices/' + d.id, { method: 'DELETE' }); loaders.devices(); } catch (e) { fail(e); }
    }, true]
  ];
  return el('tr', {},
    el('td', { class: 'mono' }, el('span', { class: 'copy', title: 'Kopieren', onclick: () => copy(d.device_id) }, d.device_id)),
    el('td', {}, badge(d.state)),
    el('td', {}, d.state === 'active' && !d.until ? 'unbegrenzt' : fmtDate(d.until)),
    el('td', { class: 'mono' }, d.license_code || '–'),
    el('td', {}, d.model || '–'),
    el('td', { title: d.android ? androidName(d.android) : '' }, d.app_version || '–',
      d.android ? el('div', { class: 'muted small' }, androidName(d.android)) : null),
    el('td', { title: fmtTime(d.last_seen) }, ago(d.last_seen)),
    el('td', {}, ipCell(d.last_ip, d.geo, () => showIps(d))),
    el('td', { class: 'wrap-text' }, d.note || ''),
    el('td', { class: 'actions' }, menuButton(d.device_id, items))
  );
}

// ---------- error reports

const KIND = { crash: 'Absturz', playback: 'Wiedergabe', error: 'Fehler' };
loaders.reports = async () => {
  try {
    const rows = await api('reports?' + new URLSearchParams({ q: $('rq').value, kind: $('rkind').value }));
    $('reportRows').replaceChildren(...(rows.length ? rows.map(reportRow)
      : [el('tr', {}, el('td', { colspan: 9, class: 'muted' }, 'Keine Fehlerberichte.'))]));
  } catch (e) { fail(e); }
};
function reportRow(r) {
  return el('tr', {},
    el('td', { title: 'Zuerst: ' + fmtTime(r.first_at) }, ago(r.at)),
    el('td', {}, el('span', { class: 'badge ' + (r.kind === 'crash' ? 'blocked' : 'expired') }, KIND[r.kind] || r.kind)),
    el('td', { class: 'wrap-text' }, el('a', { href: '#', onclick: (e) => { e.preventDefault(); showReport(r); } }, r.title)),
    el('td', {}, r.count),
    el('td', { class: 'mono' }, r.device),
    el('td', {}, r.model || '–'),
    el('td', {}, r.app_version || '–'),
    el('td', {}, r.android ? androidName(r.android) : '–'),
    el('td', { class: 'actions' }, el('button', { class: 'btn small', type: 'button', onclick: async () => {
      try { await api('reports/' + r.id, { method: 'DELETE' }); loaders.reports(); } catch (e) { fail(e); }
    } }, 'Löschen'))
  );
}
function showReport(r) {
  $('reportTitle').textContent = (KIND[r.kind] || r.kind) + ': ' + r.title;
  $('reportMeta').textContent = `${r.device} · ${r.model || '?'} · App ${r.app_version || '?'} · ${androidName(r.android)} · ${r.count}× · zuletzt ${fmtTime(r.at)}`;
  $('reportDetail').textContent = r.detail || '(keine Details)';
  $('report').showModal();
}
$('reportClose').addEventListener('click', () => $('report').close());
$('reportsClear').addEventListener('click', async () => {
  if (!confirmAction('Alle Fehlerberichte löschen?')) return;
  try { await api('reports', { method: 'DELETE' }); loaders.reports(); } catch (e) { fail(e); }
});
let reportTimer;
$('rq').addEventListener('input', () => { clearTimeout(reportTimer); reportTimer = setTimeout(loaders.reports, 250); });
$('rkind').addEventListener('change', () => loaders.reports());

// ---------- orders

const ORDER = { open: 'Offen', pending: 'Zahlung läuft', paid: 'Bezahlt', failed: 'Fehlgeschlagen', expired: 'Abgelaufen', refunded: 'Erstattet', disputed: 'Rückbuchung' };
loaders.orders = async () => {
  try {
    const [rows, info] = await Promise.all([api('orders?' + new URLSearchParams({ q: $('oq').value })),
      fetch('/api/v1/info').then((r) => r.json())]);
    const st = $('shopState');
    st.hidden = info.shop && info.shop.enabled;
    st.textContent = 'Der Shop ist aus. Er geht an, sobald STRIPE_SECRET_KEY und STRIPE_WEBHOOK_SECRET im Container gesetzt sind und unter Einstellungen mindestens ein Preis eingetragen ist.';
    $('orderRows').replaceChildren(...(rows.length ? rows.map((o) => el('tr', {},
      el('td', {}, fmtTime(o.created_at)),
      el('td', {}, el('span', { class: 'badge ' + (o.status === 'paid' ? 'active' : o.status === 'open' || o.status === 'pending' ? 'trial' : 'expired') }, ORDER[o.status] || o.status)),
      el('td', {}, PLAN[o.plan] || o.plan),
      el('td', {}, (o.amount / 100).toFixed(2) + ' ' + o.currency.toUpperCase()),
      el('td', { class: 'mono' }, o.device_id),
      el('td', {}, o.email || '–'),
      el('td', { class: 'mono' }, o.license_code || '–')
    )) : [el('tr', {}, el('td', { colspan: 7, class: 'muted' }, 'Noch keine Bestellungen.'))]));
  } catch (e) { fail(e); }
};
$('oq').addEventListener('input', debounce(() => loaders.orders()));

// ---------- sports data

const SPORT_DE = {
  FOOTBALL: 'Fußball', BASKETBALL: 'Basketball', ICE_HOCKEY: 'Eishockey', TENNIS: 'Tennis', AMERICAN_FOOTBALL: 'American Football',
  MOTORSPORT: 'Motorsport', FIGHT: 'Kampfsport', HANDBALL: 'Handball', VOLLEYBALL: 'Volleyball', DARTS: 'Darts', SNOOKER: 'Snooker',
  WINTER: 'Wintersport', CYCLING: 'Radsport', GOLF: 'Golf', RUGBY: 'Rugby', ATHLETICS: 'Leichtathletik', CRICKET: 'Cricket',
  BASEBALL: 'Baseball', OTHER: 'Weiterer Sport'
};
const SPORT_STATUS = { live: ['Live', 'live'], scheduled: ['Geplant', 'trial'], finished: ['Beendet', 'unused'], cancelled: ['Abgesagt', 'expired'] };
let sportsData = null;

function logoImg(url) {
  return url ? el('img', { src: url, alt: '', class: 'logo-sm', loading: 'lazy', referrerpolicy: 'no-referrer' }) : null;
}

function renderSports() {
  if (!sportsData) return;
  const q = $('spQ').value.trim().toLowerCase();
  const sport = $('spSport').value, status = $('spStatus').value, source = $('spSource').value, tvOnly = $('spTv').value === '1';
  const list = sportsData.fixtures.filter((f) =>
    (!sport || f.sport === sport) && (!status || f.status === status) && (!source || f.source === source) &&
    (!tvOnly || (f.tv && f.tv.length)) &&
    (!q || [f.home, f.away, f.title, f.league, f.country, ...(f.tv || []).map((t) => t.channel)].filter(Boolean).join(' ').toLowerCase().includes(q)));
  const rows = list.slice(0, 1500).map((f) => {
    const st = SPORT_STATUS[f.status] || [f.status, ''];
    const match = f.home
      ? el('div', {}, el('div', { class: 'team-line' }, logoImg(f.home_logo), f.home), el('div', { class: 'team-line' }, logoImg(f.away_logo), f.away))
      : el('div', {}, f.title || '–');
    return el('tr', {},
      el('td', {}, fmtTime(f.start)),
      el('td', {}, SPORT_DE[f.sport] || f.sport),
      el('td', {}, el('div', { class: 'team-line' }, logoImg(f.league_logo), f.league || '–'), f.country ? el('div', { class: 'muted' }, f.country) : null),
      el('td', {}, match),
      el('td', {}, el('span', { class: 'badge ' + st[1] }, st[0] + (f.status === 'live' && f.elapsed != null ? ` ${f.elapsed}'` : ''))),
      el('td', { class: 'score' }, f.score_home != null && f.score_away != null ? `${f.score_home}:${f.score_away}` : '–'),
      el('td', { class: 'tv-list' }, f.tv && f.tv.length ? f.tv.map((t) => t.channel + (t.country ? ` (${t.country})` : '')).join(', ') : '–'),
      el('td', {}, f.source === 'api-sports' ? 'API-Sports' : 'TheSportsDB'));
  });
  $('sportsRows').replaceChildren(...(rows.length ? rows
    : [el('tr', {}, el('td', { colspan: 8, class: 'muted' }, sportsData.fixtures.length ? 'Keine Treffer für diese Filter.' : 'Noch keine Sportdaten abgerufen. Schlüssel in der docker-compose.yml prüfen und „Jetzt neu abrufen“ drücken.'))]));
  const bySport = {};
  for (const f of sportsData.fixtures) bySport[f.sport] = (bySport[f.sport] || 0) + 1;
  const live = sportsData.fixtures.filter((f) => f.status === 'live').length;
  const withTv = sportsData.fixtures.filter((f) => f.tv && f.tv.length).length;
  const st = sportsData.status || {};
  $('sportsSummary').textContent = `${sportsData.fixtures.length} Spiele/Ereignisse · ${live} live · ${withTv} mit TV-Sender · angezeigt: ${list.length}` +
    (list.length > 1500 ? ' (die ersten 1500)' : '') + ' · ' +
    Object.entries(bySport).sort((a, b) => b[1] - a[1]).map(([k, n]) => `${SPORT_DE[k] || k} ${n}`).join(', ') +
    ` · API-Sports: ${st.api_sports ? 'an' : 'aus'} · TheSportsDB: ${st.sportsdb_premium ? 'Premium' : 'kostenlos'}` +
    ` · Stand ${new Date(sportsData.generated).toLocaleTimeString('de-DE')}`;
}

loaders.sports = async () => {
  try {
    sportsData = await api('sports');
    const sel = $('spSport');
    const current = sel.value;
    const sports = [...new Set(sportsData.fixtures.map((f) => f.sport))].sort((a, b) => (SPORT_DE[a] || a).localeCompare(SPORT_DE[b] || b));
    sel.replaceChildren(el('option', { value: '' }, 'Alle Sportarten'), ...sports.map((k) => el('option', { value: k }, SPORT_DE[k] || k)));
    sel.value = sports.includes(current) ? current : '';
    renderSports();
  } catch (e) { fail(e); }
};
for (const id of ['spSport', 'spStatus', 'spSource', 'spTv']) $(id).addEventListener('change', renderSports);
$('spQ').addEventListener('input', debounce(renderSports));
$('spRefresh').addEventListener('click', async () => {
  try {
    await api('meta/refresh', { method: 'POST', body: {} });
    $('sportsSummary').textContent = 'Abruf läuft … die Liste lädt in ein paar Sekunden neu.';
    setTimeout(() => loaders.sports(), 6000);
  } catch (e) { fail(e); }
});

// ---------- settings

loaders.settings = async () => {
  try {
    const s = await api('settings');
    $('sTrial').value = s.trial_days;
    $('sShop').value = s.shop_url;
    $('sContact').value = s.contact;
    $('sMessage').value = s.app_message;
    $('pMonth').value = s.price_month; $('pYear').value = s.price_year; $('pLife').value = s.price_lifetime;
    $('pCur').value = s.currency; $('pNote').value = s.price_note;
    $('publicKey').textContent = s.public_key;
  } catch (e) { fail(e); }
  loadMeta();
};

async function loadMeta() {
  try {
    const m = await api('meta');
    const t = (v) => (v ? new Date(v).toLocaleString('de-DE') : '–');
    const rows = [
      el('tr', {}, el('td', {}, 'API-Sports'), el('td', {}, m.api_sports ? 'Schlüssel gesetzt' : 'kein Schlüssel (APISPORTS_KEY)'), el('td', {}, m.sports.join(', ')), el('td', {}, '')),
      el('tr', {}, el('td', {}, 'TMDB'), el('td', {}, m.tmdb ? 'Schlüssel gesetzt' : 'kein Schlüssel (TMDB_API_KEY)'), el('td', {}, ''), el('td', {}, ''))
    ];
    for (const [name, s] of Object.entries(m.sources).sort()) {
      const count = [s.fixtures ?? s.channels, s.used_today != null ? `${s.used_today}/${m.daily_limit} heute` : null,
        s.remaining != null ? `Rest ${s.remaining}` : null].filter((x) => x != null).join(' · ');
      const label = name.startsWith('epg:') ? 'Zusatz-EPG ' + name.slice(4) : name;
      rows.push(el('tr', {}, el('td', {}, label), el('td', {}, s.missing ? 'bei epgshare01 nicht vorhanden' : t(s.ok)), el('td', {}, count),
        el('td', {}, s.missing ? '' : (s.error || ''))));
    }
    $('metaRows').replaceChildren(...rows);
  } catch (e) { fail(e); }
}
$('metaRefresh').addEventListener('click', async () => {
  try { await api('meta/refresh', { method: 'POST', body: {} }); setTimeout(loadMeta, 4000); } catch (e) { fail(e); }
});
$('settingsForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  try {
    await api('settings', { method: 'PUT', body: {
      trial_days: $('sTrial').value, shop_url: $('sShop').value, contact: $('sContact').value, app_message: $('sMessage').value,
      price_month: $('pMonth').value, price_year: $('pYear').value, price_lifetime: $('pLife').value,
      currency: $('pCur').value, price_note: $('pNote').value
    } });
    toast('Gespeichert');
  } catch (err) { fail(err); }
});

// ---------- log

loaders.log = async () => {
  try {
    const rows = await api('events?limit=500');
    $('logRows').replaceChildren(...rows.map(eventRow));
  } catch (e) { fail(e); }
};

// ---------- account

$('pwForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const msg = $('pwMsg');
  try {
    await api('password', { method: 'POST', body: { current: $('pwCur').value, next: $('pwNew').value } });
    msg.className = 'notice ok';
    msg.textContent = 'Passwort geändert – bitte neu anmelden.';
    msg.hidden = false;
    setTimeout(showLogin, 1500);
  } catch (err) {
    msg.className = 'notice bad';
    msg.textContent = ERRORS[err.message] || 'Fehler: ' + err.message;
    msg.hidden = false;
  }
  $('pwCur').value = '';
  $('pwNew').value = '';
});

// ---------- start

api('me').then((me) => showPanel(me.username)).catch(() => showLogin());
