import { describe, expect, it } from "vitest";
import { decide, type Ticket } from "./decision";

const claims = { tid: "ticket", sid: "show", v: 2 };
const ticket: Ticket = { ticketId: claims.tid, code: "TBX-1", ticketTypeName: "Hạng A", status: "valid", qrVersion: 2 };
const first = { firstScannedAt: "2026-12-09T12:00:00Z", firstGate: "A" };

describe("gate decisions", () => {
  it("accepts a matching ticket", () => {
    expect(decide(claims, claims.sid, ticket)).toEqual({ outcome: "accepted", missing: false });
  });

  it("accepts a signed ticket issued after the manifest", () => {
    expect(decide(claims, claims.sid)).toEqual({ outcome: "accepted", missing: true });
  });

  it("rejects another showtime", () => {
    expect(decide(claims, "other", ticket)).toEqual({ outcome: "wrong_showtime" });
  });

  it("E9 rejects a QR without verified claims", () => {
    expect(decide(null, claims.sid, ticket)).toEqual({ outcome: "invalid_signature" });
  });

  it("rejects revoked tickets and mismatched QR versions", () => {
    expect(decide(claims, claims.sid, { ...ticket, status: "revoked" })).toEqual({ outcome: "revoked" });
    expect(decide(claims, claims.sid, { ...ticket, qrVersion: 3 })).toEqual({ outcome: "revoked" });
  });

  it("reports the first scan from the manifest or device", () => {
    expect(decide(claims, claims.sid, { ...ticket, usedAt: first.firstScannedAt, usedGate: first.firstGate }))
      .toEqual({ outcome: "already_used", first });
    expect(decide(claims, claims.sid, ticket, first)).toEqual({ outcome: "already_used", first });
  });
});
