import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';
import { book } from './booking.js';
import { hold, join, json, observe, profile, request, sleepMs, status, queued, ticketTypes, webhookShowtime, webhookTicket } from './helpers.js';
import { queueOptions, runQueueUsers } from './queue-flow.js';

export { handleSummary } from './helpers.js';

const flush = __ENV.CHAOS_MODE === 'flush';
const stopAfter = profile === 'smoke' ? 6 : 60;
const outageSeconds = profile === 'smoke' ? 8 : 30;
const start = Number(__ENV.CHAOS_START_EPOCH || 0) * 1000;
const probeBuyer = 19999;
const controlled = new Rate('chaos_hold_controlled');
const probes = new Counter('chaos_hold_probes');
const holdFailureMs = new Trend('chaos_hold_probe_ms', true);
const queueOutcomes = new Counter('chaos_queue_outcomes');
const queueRecoveryMs = new Trend('chaos_queue_recovery_ms', true);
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
  ...(flush ? { unexpected_5xx: [{ threshold: 'count==0', abortOnFail: true }] }
    : { chaos_rate_limit_fail_open: ['rate==1'] }),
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

async function queueProbe(queueId, phase, buyer = probeBuyer) {
  const response = await status(buyer, queueId, !flush && phase === 'down');
  queueOutcomes.add(1, {
    phase,
    status: String(response.status),
    outcome: json(response)?.state || json(response)?.code || 'unknown',
  });
  return response;
}

export async function probe(queueId) {
  if (flush) return probeFlush(queueId);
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

async function probeFlush(queueId) {
  const before = json(await queueProbe(queueId, 'before'));
  if (!before?.queueToken) exec.test.abort('Flush probe did not obtain an admitted queue token');

  const faultAt = start + stopAfter * 1000;
  await sleepMs(faultAt - 600 - Date.now());
  const waitingBuyer = probeBuyer - 1;
  const waiting = await join(waitingBuyer, 'chaos_waiting_join');
  if (!waiting?.queueId) exec.test.abort('Flush probe could not join the queue before FLUSHDB');
  await queueProbe(waiting.queueId, 'waiting_before', waitingBuyer);

  await sleepMs(faultAt + 1400 - Date.now());
  const results = await Promise.all([
    hold(probeBuyer, queued, ticketTypes[0], 1, before.queueToken, true),
    hold(probeBuyer - 1, webhookShowtime, webhookTicket, 1, null, true),
    hold(probeBuyer - 2, webhookShowtime, webhookTicket, 1, null, true),
    queueProbe(queueId, 'admitted_after_flush'),
    queueProbe(waiting.queueId, 'waiting_after_flush', waitingBuyer),
  ]);
  for (const result of results.slice(0, 3)) {
    const problem = json(result);
    const valid = result.status === 201 || (result.status >= 400 && result.status < 600 &&
      String(result.headers['Content-Type']).includes('application/problem+json') &&
      Boolean(problem?.code && problem?.detail));
    probes.add(1, { status: String(result.status), outcome: problem?.code || 'created' });
    holdFailureMs.add(result.timings.duration);
    controlled.add(valid);
    if (!valid) exec.test.abort(`Uncontrolled hold response after FLUSHDB: HTTP ${result.status}`);
  }
  console.log(`FLUSHDB holds: ${results.slice(0, 3).map((r) => r.status).join(', ')}`);
  console.log(`FLUSHDB queue started as ${before.state}/${waiting.state} and polled as ${results.slice(3)
    .map((r) => `${r.status} ${json(r)?.code || ''}`).join(', ')}`);
  // Retry the same affected buyer, spaced to stay within the user rate limit.
  for (let attempt = 0; attempt < 5; attempt++) {
    await sleepMs(faultAt + 3000 + attempt * 7000 - Date.now());
    const replacement = await join(waitingBuyer, 'chaos_rejoin');
    if (replacement?.queueId && replacement.queueId !== waiting.queueId) {
      const elapsed = Date.now() - faultAt;
      queueRecoveryMs.add(elapsed);
      console.log(`FLUSHDB queue reopened after ${elapsed} ms (new queueId issued)`);
      return;
    }
  }
  exec.test.abort('Queue did not issue a new queueId after FLUSHDB');

}
