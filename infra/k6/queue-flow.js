import exec from 'k6/execution';
import { Counter } from 'k6/metrics';
import { admissions, join, json, profile, sleepMs, status, summaryOptions } from './helpers.js';

const load = {
  smoke: { buyers: 50, batch: 5, arrivalSeconds: 10, pollSeconds: 12 },
  laptop: { buyers: 5000, batch: 50, arrivalSeconds: 60, pollSeconds: 300 },
  full: { buyers: 20000, batch: 50, arrivalSeconds: 60, pollSeconds: 300 },
}[profile];
const pollLate = new Counter('queue_poll_deadlines_missed');

export function queueOptions(booking, chaos = false) {
  const shards = load.buyers / load.batch;
  const rate = shards;
  return {
    ...summaryOptions,
    scenarios: {
      queue: {
        executor: 'ramping-arrival-rate',
        exec: 'queueUsers',
        startRate: rate,
        timeUnit: `${load.arrivalSeconds}s`,
        stages: [{ target: rate, duration: `${load.arrivalSeconds}s` }],
        preAllocatedVUs: shards,
        maxVUs: shards,
        gracefulStop: `${load.pollSeconds + 50}s`,
      },
    },
    thresholds: {
      ...(!chaos && { join_ms: ['p(95)<200'], 'step_failed{step:join}': ['rate<0.005'] }),
      ...(booking && { hold_ms: ['p(95)<300'] }),
      ...(!chaos && { unexpected_5xx: ['count==0'] }),
      dropped_iterations: ['count==0'],
      ...(booking && { 'booking_holds_created': ['count>0'] }),
    },
  };
}

async function queueUser(buyer, offset, admitted, keepPolling, chaos) {
  await sleepMs(offset);
  const entry = await join(buyer);
  if (!entry?.queueId) return;
  const until = Date.now() + load.pollSeconds * 1000;
  let nextPoll = Date.now();
  let entered = false;

  while (nextPoll < until) {
    await sleepMs(nextPoll - Date.now());
    const response = await status(buyer, entry.queueId, chaos);
    const state = json(response);
    if (response.status === 200 && state?.queueToken && !entered) {
      entered = true;
      admissions.add(1);
      if (!keepPolling) {
        await admitted(buyer, state.queueToken);
        return;
      }
    }
    nextPoll += 3000;
    while (nextPoll < Date.now() && nextPoll < until) {
      pollLate.add(1);
      nextPoll += 3000;
    }
  }
}

export function runQueueUsers(admitted, keepPolling = false, chaos = false) {
  const shard = exec.scenario.iterationInTest;
  const interval = load.arrivalSeconds * 1000 / load.buyers;
  const first = shard * load.batch;
  if (first >= load.buyers) return;
  const buyerOffset = chaos && profile === 'smoke' ? 100 : 0;
  return Promise.all(
    Array.from({ length: load.batch }, (_, index) =>
      queueUser(buyerOffset + first + index, index * interval, admitted, keepPolling, chaos)),
  );
}
