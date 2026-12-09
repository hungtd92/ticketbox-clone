import type { components } from "@ticketbox/api-client";
import type { TicketClaims } from "./verify";

export type Ticket = components["schemas"]["CheckinManifestTicket"];
export type FirstScan = { firstScannedAt: string; firstGate?: string };
export type Decision =
  | { outcome: "accepted"; missing: boolean }
  | { outcome: "already_used"; first: FirstScan }
  | { outcome: "wrong_showtime" | "invalid_signature" | "revoked" };

export function decide(
  claims: TicketClaims | null,
  showtimeId: string,
  ticket?: Ticket,
  previous?: FirstScan,
): Decision {
  if (!claims) return { outcome: "invalid_signature" };
  if (claims.sid !== showtimeId) return { outcome: "wrong_showtime" };
  if (ticket && (ticket.status === "revoked" || ticket.qrVersion !== claims.v)) return { outcome: "revoked" };
  if (ticket?.usedAt) return { outcome: "already_used", first: { firstScannedAt: ticket.usedAt, firstGate: ticket.usedGate } };
  if (previous) return { outcome: "already_used", first: previous };
  return { outcome: "accepted", missing: !ticket };
}
