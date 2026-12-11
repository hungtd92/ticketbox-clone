import { Counter, Rate, Trend } from 'k6/metrics';
import { hold, json, order, pay, queued, sleepMs, tickets, ticketTypes } from './helpers.js';
import { queueOptions, runQueueUsers } from './queue-flow.js';

export { handleSummary } from './helpers.js';
const holdsCreated = new Counter('booking_holds_created');
const expiredByDesign = new Counter('booking_abandoned');
const ticketReady = new Rate('booking_ticket_ready');
const paymentToTicket = new Trend('payment_to_ticket_ms', true);
export const options = queueOptions(true);

export async function book(buyer, queueToken) {
  const bucket = buyer % 100;
  const type = ticketTypes[bucket < 56 ? 0 : bucket < 88 ? 1 : 2];
  const qty = buyer % 4 + 1;
  const reservation = await hold(buyer, queued, type, qty, queueToken);
  if (reservation.status !== 201) return;
  holdsCreated.add(1);
  if (Math.floor(buyer / 4) % 5 === 0) {
    expiredByDesign.add(1);
    return;
  }
  const pending = await order(buyer, json(reservation).holdId);
  if (!pending) return;

  const started = Date.now();
  if (!(await pay(pending.paymentUrl))) {
    ticketReady.add(false);
    return;
  }
  for (let poll = 0; poll < 8; poll++) {
    if (await tickets(buyer, pending.orderId, qty)) {
      paymentToTicket.add(Date.now() - started);
      ticketReady.add(true);
      return;
    }
    await sleepMs(3000);
  }
  ticketReady.add(false);
}

export function queueUsers() {
  return runQueueUsers(book);
}
