import { verifyAsync } from "@noble/ed25519";
import type { components } from "@ticketbox/api-client";

type QrKey = components["schemas"]["CheckinQrKey"];
export type TicketClaims = { tid: string; sid: string; v: number };

const uuid = /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i;
const base64url = /^[\w-]+$/;
const encoder = new TextEncoder();
const decoder = new TextDecoder("utf-8", { fatal: true });

function decode(segment: string) {
  if (!base64url.test(segment)) throw new Error("Invalid base64url");
  const binary = atob(segment.replace(/-/g, "+").replace(/_/g, "/"));
  const canonical = btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
  if (segment !== canonical) throw new Error("Invalid base64url");
  return Uint8Array.from(binary, (byte) => byte.charCodeAt(0));
}

export async function verifyTicket(qr: string, key: QrKey): Promise<TicketClaims | null> {
  if (qr.length > 4096) return null;
  const parts = qr.split(".");
  if (parts.length !== 3) return null;
  const [header, payload, signature] = parts;
  try {
    const { alg, kid } = JSON.parse(decoder.decode(decode(header)));
    if (key.alg !== "EdDSA" || alg !== "EdDSA" || kid !== key.kid) return null;
    const verified = await verifyAsync(decode(signature), encoder.encode(`${header}.${payload}`), decode(key.publicKey), { zip215: false });
    if (!verified) return null;
    const { tid, sid, v } = JSON.parse(decoder.decode(decode(payload)));
    if (typeof tid !== "string" || typeof sid !== "string" || !uuid.test(tid) || !uuid.test(sid)
      || !Number.isSafeInteger(v) || v < 1 || v > 2_147_483_647) return null;
    return { tid: tid.toLowerCase(), sid: sid.toLowerCase(), v };
  } catch {
    return null;
  }
}
