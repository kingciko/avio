// Shop with Stripe Checkout. The customer buys in the portal (so the device is
// known); Stripe hosts the payment page (cards, Apple Pay, Google Pay, PayPal,
// Revolut Pay, Klarna, … – whatever is switched on in the Stripe dashboard).
// Stripe confirms the payment by calling our webhook; only then a licence is
// created and activated on the device. No third-party packages: the Stripe
// API is called with fetch and the webhook signature is checked by hand.
import { createHmac, timingSafeEqual, randomUUID } from 'node:crypto';

// Fixed API version, so a dashboard upgrade cannot change the payloads under us.
const STRIPE_VERSION = '2025-03-31.basil';
import { HttpError } from './http.js';
import { getSettings, logEvent } from './db.js';
import { newLicenseCode } from './crypto.js';
import { PLANS, activate } from './licensing.js';

const PLAN_NAMES = { month: 'AVIO Lizenz – 1 Monat', year: 'AVIO Lizenz – 1 Jahr', lifetime: 'AVIO Lizenz – Lifetime' };
const SHOP_PLANS = ['month', 'year', 'lifetime'];

export function shopConfig() {
  return {
    secretKey: process.env.STRIPE_SECRET_KEY || '',
    webhookSecret: process.env.STRIPE_WEBHOOK_SECRET || '',
    automaticTax: process.env.STRIPE_AUTOMATIC_TAX === '1'
  };
}

/** Plans with prices from the admin settings; empty when the shop is off. */
export function offers(db) {
  const s = getSettings(db);
  if (!shopConfig().secretKey) return { enabled: false, plans: [] };
  const plans = SHOP_PLANS
    .map((plan) => ({ plan, price: s['price_' + plan] }))
    .filter((p) => p.price)
    .map((p) => ({ plan: p.plan, amount: Math.round(Number(p.price) * 100), days: PLANS[p.plan].days }));
  return { enabled: plans.length > 0, plans, currency: s.currency || 'eur', note: s.price_note || '' };
}

async function stripe(path, params) {
  const { secretKey } = shopConfig();
  let res;
  try {
    res = await fetch('https://api.stripe.com/v1/' + path, {
    method: 'POST',
    headers: {
      Authorization: 'Bearer ' + secretKey,
      'Content-Type': 'application/x-www-form-urlencoded',
      'Stripe-Version': STRIPE_VERSION,
      // A retried request must not create a second checkout.
      'Idempotency-Key': randomUUID()
    },
    body: new URLSearchParams(params).toString(),
    signal: AbortSignal.timeout(20_000)
  });
  } catch (e) {
    // No connection to Stripe (DNS, firewall, timeout …).
    console.error(new Date().toISOString(), 'Stripe nicht erreichbar:', e?.cause?.code || e?.cause?.message || e?.message);
    throw new HttpError(502, 'payment_unavailable');
  }
  const body = await res.json().catch(() => ({}));
  if (!res.ok) {
    console.error(new Date().toISOString(), 'Stripe-Fehler', res.status, body?.error?.type, body?.error?.code, body?.error?.message);
    throw new HttpError(502, 'payment_unavailable');
  }
  return body;
}

/** Starts a Stripe Checkout for this device; returns the payment page address. */
export async function checkout(db, device, body, origin) {
  const offer = offers(db);
  if (!offer.enabled) throw new HttpError(409, 'shop_closed');
  const item = offer.plans.find((p) => p.plan === body.plan);
  if (!item) throw new HttpError(400, 'bad_plan');
  // Digital content: the customer agrees that delivery starts at once and the
  // right of withdrawal ends with it (§ 356 Abs. 5 BGB).
  if (body.waiver !== true) throw new HttpError(400, 'waiver_required');
  const params = {
    mode: 'payment',
    success_url: `${origin}/portal?paid={CHECKOUT_SESSION_ID}`,
    cancel_url: `${origin}/portal?canceled=1`,
    client_reference_id: device.device_id,
    locale: 'auto',
    'line_items[0][quantity]': '1',
    'line_items[0][price_data][currency]': offer.currency,
    'line_items[0][price_data][unit_amount]': String(item.amount),
    'line_items[0][price_data][product_data][name]': PLAN_NAMES[item.plan],
    'line_items[0][price_data][product_data][description]': 'Geräte-ID ' + device.device_id,
    'metadata[device_id]': device.device_id,
    'metadata[plan]': item.plan,
    'metadata[waiver_at]': new Date().toISOString(),
    'payment_intent_data[metadata][device_id]': device.device_id,
    'payment_intent_data[metadata][plan]': item.plan,
    // The payment page closes after 24 h; unfinished orders are removed then.
    expires_at: String(Math.floor(Date.now() / 1000) + 23 * 3600 + 55 * 60)
  };
  if (shopConfig().automaticTax) params['automatic_tax[enabled]'] = 'true';
  const session = await stripe('checkout/sessions', params);
  db.prepare(`INSERT INTO orders(session_id, device_id, plan, amount, currency, status, created_at)
              VALUES(?, ?, ?, ?, ?, 'open', ?)`)
    .run(session.id, device.device_id, item.plan, item.amount, offer.currency, Date.now());
  logEvent(db, 'order_started', `${device.device_id} · ${item.plan}`);
  return { url: session.url };
}

/** Order status for the portal after returning from Stripe. */
export function orderStatus(db, device, sessionId) {
  const order = db.prepare('SELECT * FROM orders WHERE session_id = ? AND device_id = ?').get(String(sessionId || ''), device.device_id);
  if (!order) throw new HttpError(404, 'not_found');
  return { status: order.status, plan: order.plan, license_code: order.license_code };
}

/** Checks the Stripe-Signature header (HMAC-SHA256 over "timestamp.body"). */
export function verifySignature(raw, header, secret, now = Date.now()) {
  if (!secret || !header) return false;
  const items = String(header).split(',').map((p) => {
    const i = p.indexOf('=');
    return [p.slice(0, i).trim(), p.slice(i + 1).trim()];
  });
  const t = items.find(([k]) => k === 't')?.[1];
  const signatures = items.filter(([k]) => k === 'v1').map(([, v]) => v);
  if (!t || !signatures.length) return false;
  if (Math.abs(now / 1000 - Number(t)) > 300) return false;
  const expected = createHmac('sha256', secret).update(`${t}.`).update(raw).digest();
  return signatures.some((sig) => {
    const given = Buffer.from(sig, 'hex');
    return given.length === expected.length && timingSafeEqual(given, expected);
  });
}

/** Creates the licence for a paid order and activates it on the device (once). */
function fulfil(db, session) {
  const order = db.prepare('SELECT * FROM orders WHERE session_id = ?').get(session.id);
  if (!order) { logEvent(db, 'order_unknown', session.id); return; }
  if (order.status === 'paid') return;   // Stripe may send an event twice
  if (session.amount_total !== order.amount || String(session.currency).toLowerCase() !== order.currency) {
    db.prepare("UPDATE orders SET status = 'failed' WHERE id = ?").run(order.id);
    logEvent(db, 'order_mismatch', `${session.id} · ${session.amount_total} ${session.currency}`);
    return;
  }
  const email = session.customer_details?.email ? String(session.customer_details.email).slice(0, 200) : null;
  let code;
  for (;;) {
    code = newLicenseCode();
    try {
      db.prepare(`INSERT INTO licenses(code, plan, duration_days, max_devices, customer, note, created_at)
                  VALUES(?, ?, ?, 1, ?, ?, ?)`)
        .run(code, order.plan, PLANS[order.plan].days, email, 'Shop · ' + session.id, Date.now());
      break;
    } catch (e) { if (!String(e.message).includes('UNIQUE')) throw e; }
  }
  const paymentIntent = typeof session.payment_intent === 'string' ? session.payment_intent : session.payment_intent?.id || null;
  db.prepare("UPDATE orders SET status = 'paid', paid_at = ?, email = ?, license_code = ?, payment_intent = ? WHERE id = ?")
    .run(Date.now(), email, code, paymentIntent, order.id);
  logEvent(db, 'order_paid', `${order.device_id} · ${order.plan} · ${(order.amount / 100).toFixed(2)} ${order.currency.toUpperCase()}`);
  try {
    activate(db, { device_id: order.device_id, code });
  } catch (e) {
    // The code stays valid; the customer (or you) can activate it by hand.
    logEvent(db, 'order_activation_failed', `${order.device_id} · ${code} · ${e.code || e.message}`);
  }
}

/** Refund or chargeback: the licence bought with this payment is revoked. */
function revokeForPayment(db, paymentIntent, reason) {
  if (!paymentIntent) return;
  const order = db.prepare('SELECT * FROM orders WHERE payment_intent = ?').get(paymentIntent);
  if (!order || order.status === reason) return;
  db.prepare('UPDATE orders SET status = ? WHERE id = ?').run(reason, order.id);
  if (order.license_code) db.prepare('UPDATE licenses SET revoked = 1 WHERE code = ?').run(order.license_code);
  logEvent(db, 'order_' + reason, `${order.device_id} · ${order.license_code || '–'}`);
}

/** Stripe webhook: only signed events are processed. */
export function webhook(db, raw, signature) {
  const { webhookSecret } = shopConfig();
  if (!verifySignature(raw, signature, webhookSecret)) throw new HttpError(400, 'bad_signature');
  let event;
  try { event = JSON.parse(raw.toString('utf8')); } catch { throw new HttpError(400, 'bad_json'); }
  const object = event?.data?.object;
  if (event.type === 'charge.refunded' && object?.object === 'charge') {
    // Only a full refund revokes the licence.
    if (object.refunded) revokeForPayment(db, object.payment_intent, 'refunded');
    return { ok: true };
  }
  if (event.type === 'charge.dispute.created' && object?.object === 'dispute') {
    revokeForPayment(db, object.payment_intent, 'disputed');
    return { ok: true };
  }
  const session = object;
  if (!session || session.object !== 'checkout.session') return { ignored: true };
  switch (event.type) {
    case 'checkout.session.completed':
      // Bank payments (e.g. SEPA) complete later: then "async_payment_succeeded" follows.
      if (session.payment_status === 'paid' || session.payment_status === 'no_payment_required') fulfil(db, session);
      // Paid by bank transfer/SEPA: money arrives later, keep the order until then.
      else db.prepare("UPDATE orders SET status = 'pending' WHERE session_id = ? AND status = 'open'").run(session.id);
      break;
    case 'checkout.session.async_payment_succeeded':
      fulfil(db, session);
      break;
    case 'checkout.session.async_payment_failed':
      db.prepare("UPDATE orders SET status = 'failed' WHERE session_id = ? AND status IN ('open', 'pending')").run(session.id);
      logEvent(db, 'order_failed', session.id);
      break;
    case 'checkout.session.expired':
      db.prepare("UPDATE orders SET status = 'expired' WHERE session_id = ? AND status = 'open'").run(session.id);
      break;
    default:
      return { ignored: true };
  }
  return { ok: true };
}

const HOUR = 3_600_000;
/**
 * Housekeeping: orders whose payment page was never finished are deleted after
 * 24 hours (Stripe closes the page then), failed/expired ones after 7 days.
 * Paid, pending (bank transfer), refunded and disputed orders stay.
 */
export function cleanupOrders(db, now = Date.now()) {
  const open = db.prepare("DELETE FROM orders WHERE status = 'open' AND created_at < ?").run(now - 24 * HOUR).changes;
  const dead = db.prepare("DELETE FROM orders WHERE status IN ('expired', 'failed') AND created_at < ?").run(now - 7 * 24 * HOUR).changes;
  if (open + dead) logEvent(db, 'orders_cleaned', `${open} offen, ${dead} abgelaufen/fehlgeschlagen`);
  return open + dead;
}

export function listOrders(db, query) {
  cleanupOrders(db);
  const q = `%${String(query.q || '').trim()}%`;
  return db.prepare(`SELECT * FROM orders WHERE device_id LIKE ? OR IFNULL(email,'') LIKE ? OR IFNULL(license_code,'') LIKE ?
                     ORDER BY id DESC LIMIT 1000`).all(q, q, q);
}
