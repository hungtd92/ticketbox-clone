import exec from 'k6/execution';
import { Counter, Rate } from 'k6/metrics';
import { hold, json, observe, order, profile, summaryOptions, webhook, webhookShowtime, webhookTicket } from './helpers.js';

export { handleSummary } from './helpers.js';

const orders = { smoke: 10, laptop: 120, full: 500 }[profile];
const invalidRejected = new Rate('invalid_webhook_rejected');
const invalidCount = new Counter('invalid_webhook_count');
const deliveries = new Counter('valid_webhook_count');

export const options = {
  ...summaryOptions,
  setupTimeout: '55s',
  scenarios: {
    storm: {
      executor: 'per-vu-iterations',
      vus: Math.min(orders, 100),
      iterations: Math.ceil(orders / Math.min(orders, 100)),
      maxDuration: '40s',
    },
  },
  thresholds: {
    invalid_webhook_rejected: ['rate==1'],
    invalid_webhook_count: [`count==${orders * 0.4}`],
    valid_webhook_count: [`count==${orders * 4}`],
    'step_failed{step:webhook}': ['rate==0'],
    unexpected_5xx: ['count==0'],
  },
};

export async function setup() {
  if (!__ENV.MOCK_PAYMENT_SECRET) throw new Error('MOCK_PAYMENT_SECRET is required');
  const pending = [];
  for (let first = 0; first < orders; first += 50) {
    const group = await Promise.all(
      Array.from({ length: Math.min(50, orders - first) }, async (_, index) => {
        const buyer = first + index;
        const reservation = await hold(buyer, webhookShowtime, webhookTicket, 1);
        if (reservation.status !== 201) throw new Error(`Webhook setup hold failed: ${reservation.status}`);
        const result = await order(buyer, json(reservation).holdId);
        if (result?.status !== 'pending') throw new Error('Webhook setup did not create a pending order');
        return result;
      }),
    );
    pending.push(...group);
  }
  return pending;
}

export default async function storm(pending) {
  const buyer = exec.scenario.iterationInTest;
  if (buyer >= orders) return;
  const timestamp = String(Math.floor(Date.now() / 1000));
  const responsePromises = Array.from({ length: [3, 4, 4, 4, 5][buyer % 5] },
    () => webhook(buyer, pending[buyer], timestamp));
  const invalid = buyer % 5 < 2;
  if (invalid) responsePromises.push(webhook(buyer, pending[buyer], timestamp, true));
  const responses = await Promise.all(responsePromises);
  if (invalid) {
    const response = responses.pop();
    const rejected = response.status === 401 && json(response)?.code === 'signature_invalid';
    invalidRejected.add(rejected);
    invalidCount.add(1);
    observe('webhook', response, rejected);
  }
  for (const response of responses) {
    deliveries.add(1);
    observe('webhook', response, response.status === 200);
  }
}
