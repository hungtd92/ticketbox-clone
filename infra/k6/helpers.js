import crypto from 'k6/crypto';
import http from 'k6/http';
import { SharedArray } from 'k6/data';
import { Counter, Rate, Trend } from 'k6/metrics';
import { setTimeout } from 'k6/timers';

export const profile = __ENV.PROFILE || 'smoke';
export const api = 'http://host.docker.internal:8180';
const mockPayment = 'http://host.docker.internal:8181';
const id = (suffix) => `019b76da-a800-7000-8100-0000000000${suffix}`;
export const queued = id('0a');
export const webhookShowtime = id('0b');
export const ticketTypes = ['11', '12', '13'].map(id);
export const webhookTicket = id('14');

const tokens = new SharedArray('loadtest buyers', () =>
  JSON.parse(open('/results/tokens.json')),
);

const failures = new Rate('step_failed');
export const serverErrors = new Counter('unexpected_5xx');
export const admissions = new Counter('queue_admissions_seen');
const latency = Object.fromEntries(
  ['join', 'status', 'hold', 'order', 'payment', 'ticket_poll', 'webhook', 'auth_probe'].map(
    (step) => [step, new Trend(`${step}_ms`, true)],
  ),
);
const runId = __ENV.LOAD_RUN_ID || 'inspect';
export const sleepMs = (ms) => new Promise((resolve) => setTimeout(resolve, Math.max(ms, 0)));

export function json(response) {
  try {
    return response.json();
  } catch {
    return null;
  }
}

export function observe(step, response, ok, countServerError = true) {
  latency[step].add(response.timings.duration);
  failures.add(!ok, { step });
  serverErrors.add(Number(countServerError && response.status >= 500), { step });
  return response;
}

export function request(method, path, buyer, body, step, headers = {}, timeout = '8s') {
  return http.asyncRequest(method, api + path, body == null ? null : JSON.stringify(body), {
    headers: {
      ...(buyer == null ? {} : { Authorization: `Bearer ${tokens[buyer]}` }),
      ...(body == null ? {} : { 'Content-Type': 'application/json' }),
      ...headers,
    },
    tags: { name: step },
    timeout,
  });
}

function key(step, buyer) {
  return { 'Idempotency-Key': `${runId}-${step}-${buyer}` };
}

export async function join(buyer, step = 'join') {
  const response = await request('POST', `/api/v1/showtimes/${queued}/queue/join`, buyer, null, step, {
    ...key(step, buyer),
    'X-Turnstile-Token': 'dev-pass',
  });
  const entry = json(response);
  observe('join', response, response.status === 200 && Boolean(entry?.queueId));
  return response.status === 200 ? entry : null;
}

export async function status(buyer, queueId, outage = false) {
  const response = await request('GET', `/api/v1/queue/${queueId}`, buyer, null, 'status');
  observe('status', response, response.status === 200, !outage);
  return response;
}

export async function hold(buyer, showtimeId, ticketTypeId, qty, queueToken, probe = false) {
  const response = await request('POST', '/api/v1/holds', buyer,
    { showtimeId, items: [{ ticketTypeId, qty }] }, 'hold', {
      ...key(probe ? 'chaos-probe-hold' : 'hold', buyer),
      ...(queueToken ? { 'X-Queue-Token': queueToken } : {}),
    });
  if (!probe) observe('hold', response, response.status === 201);
  return response;
}

export async function order(buyer, holdId) {
  const response = await request('POST', '/api/v1/orders', buyer, { holdId }, 'order', key('order', buyer));
  observe('order', response, response.status === 201);
  return response.status === 201 ? json(response) : null;
}

export async function pay(paymentUrl) {
  const url = paymentUrl.replace(/^https?:\/\/[^/]+/, mockPayment);
  const response = await http.asyncRequest('POST', url, 'action=success', {
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    redirects: 0,
    tags: { name: 'mock_payment' },
    timeout: '12s',
  });
  observe('payment', response, response.status === 303);
  return response.status === 303;
}

export async function tickets(buyer, orderId, qty) {
  const response = await request('GET', '/api/v1/me/tickets', buyer, null, 'ticket_poll');
  const body = json(response);
  const issued = Array.isArray(body) ? body.filter((ticket) => ticket.orderId === orderId) : [];
  observe('ticket_poll', response, response.status === 200);
  return issued?.length === qty;
}

export function webhook(buyer, order, timestamp, invalid = false) {
  const body = {
    txnId: `load-${invalid ? 'invalid' : 'valid'}-${runId}-${buyer}`,
    orderId: order.orderId,
    amount: order.total,
    status: 'SUCCEEDED',
    occurredAt: new Date(Number(timestamp) * 1000).toISOString(),
  };
  const signed = crypto.hmac('sha256', __ENV.MOCK_PAYMENT_SECRET, `${timestamp}.${JSON.stringify(body)}`, 'hex');
  return request('POST', '/api/v1/payments/mock/webhook', null, body, 'webhook', {
    'X-Timestamp': timestamp,
    'X-Signature': invalid ? signed.replace(/^./, (c) => c === '0' ? '1' : '0') : signed,
  });
}

export const summaryOptions = {
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max', 'count'],
  systemTags: ['name', 'method', 'status', 'scenario', 'expected_response', 'error_code'],
};

export function handleSummary(data) {
  return { [__ENV.LOAD_SUMMARY || '/results/inspect.json']: JSON.stringify(data, null, 2) };
}
