import { Counter, Rate, Trend } from 'k6/metrics';
import { book } from './booking.js';
import { hold, join, json, observe, profile, request, sleepMs, status, webhookShowtime, webhookTicket } from './helpers.js';
import { queueOptions, runQueueUsers } from './queue-flow.js';

export { handleSummary } from './helpers.js';

const stopAfter = profile === 'smoke' ? 6 : 60;
const outageSeconds = profile === 'smoke' ? 8 : 30;
const start = Number(__ENV.CHAOS_START_EPOCH || 0) * 1000;
const probeBuyer = 19999;
const controlled = new Rate('chaos_hold_controlled');
const probes = new Counter('chaos_hold_probes');
const holdFailureMs = new Trend('chaos_hold_probe_ms', true);
const queueOutcomes = new Counter('chaos_queue_outcomes');
const failOpen = new Rate('chaos_rate_limit_fail_open');

export const options = queueOptions(true, true);
// Put the probe's queue entry under the same buyer as the last booking request.
options.scenarios.probe = {
  executor: 'shared-iterations', vus: 1, iterations: 1, exec: 'probe', maxDuration: '4m',
};
Object.assign(options.thresholds, {
  chaos_hold_controlled: ['rate==1'],
  chaos_hold_probes: ['count==3'],
  chaos_hold_probe_ms: ['p(95)<2000'],
  chaos_rate_limit_fail_open: ['rate==1'],
});

export async function setup() {
  if (!start) throw new Error('Use task load:chaos or task load SCENARIO=chaos');
  const entry = await join(probeBuyer, 'chaos_probe_join');
  if (!entry?.queueId) throw new Error('Cannot create the queue entry for the Redis probe');
  if (Date.now() >= start) throw new Error('k6 setup missed the shared Redis outage clock');
  await sleepMs(start - Date.now());
  return entry.queueId;
}

export function queueUsers() {
  return runQueueUsers(book, false, true);
}

async function queueProbe(queueId, phase) {
  const response = await status(probeBuyer, queueId, phase === 'down');
  queueOutcomes.add(1, {
    phase,
    status: String(response.status),
    outcome: json(response)?.state || json(response)?.code || 'unknown',
  });
}

export async function probe(queueId) {
  await queueProbe(queueId, 'before');
  await sleepMs(start + (stopAfter + 2) * 1000 - Date.now());
  const [results, response] = await Promise.all([
    Promise.all(Array.from({ length: 3 }, (_, index) =>
      hold(probeBuyer - index, webhookShowtime, webhookTicket, 1, null, true))),
    request('GET', '/api/v1/me', probeBuyer, null, 'auth_probe'),
    queueProbe(queueId, 'down'),
  ]);
  for (const result of results) {
    const problem = json(result);
    const valid = result.status === 503 &&
      String(result.headers['Content-Type']).includes('application/problem+json') &&
      problem?.code === 'service_unavailable' &&
      Number(result.headers['Retry-After']) === problem.retryAfterSeconds &&
      problem.retryAfterSeconds > 0;
    probes.add(1, { status: String(result.status) });
    holdFailureMs.add(result.timings.duration);
    controlled.add(valid);
  }
  observe('auth_probe', response, response.status === 200);
  failOpen.add(response.status === 200);
  await sleepMs(start + (stopAfter + outageSeconds + 5) * 1000 - Date.now());
  await queueProbe(queueId, 'after');
}
