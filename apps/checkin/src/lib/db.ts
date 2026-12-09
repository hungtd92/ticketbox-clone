import { openDB, type DBSchema } from "idb";
import type { components } from "@ticketbox/api-client";
import { decide, type Decision, type Ticket } from "./decision";
import type { TicketClaims } from "./verify";

type Api = components["schemas"];
export type Manifest = Api["CheckinShowtime"] & {
  etag?: string;
  downloadedAt: string;
  qrKey: Api["CheckinQrKey"];
  tickets: Record<string, Ticket>;
};
export type Scan = Api["CheckinScan"] & {
  ticketId?: string;
  code?: string;
  gate: string;
  staffId: string;
  localOutcome: Decision["outcome"];
  syncState: "pending" | "synced";
  serverOutcome?: Api["CheckinScanResult"]["outcome"];
  firstScannedAt?: string;
  firstGate?: string;
};
type Device = { deviceId: string };
export type Staff = { id: string; name?: string };
export type Selection = { gate: string; staff: Staff; showtimeId: string };

interface CheckinDb extends DBSchema {
  manifest: { key: string; value: Manifest };
  scans: {
    key: string;
    value: Scan;
    indexes: { byTicket: [string, string, string]; byShowtime: [string, string]; bySync: [string, string]; byRecent: [string, string, string] };
  };
  meta: { key: string; value: Device | Selection };
}

let connection: ReturnType<typeof openDB<CheckinDb>> | undefined;
function database() {
  return connection ??= openDB<CheckinDb>("vehub-checkin", 1, {
    upgrade(db) {
      db.createObjectStore("manifest");
      const scans = db.createObjectStore("scans", { keyPath: "scanId" });
      scans.createIndex("byTicket", ["staffId", "showtimeId", "ticketId"]);
      scans.createIndex("byShowtime", ["staffId", "showtimeId"]);
      scans.createIndex("bySync", ["staffId", "syncState"]);
      scans.createIndex("byRecent", ["staffId", "showtimeId", "scannedAt"]);
      db.createObjectStore("meta");
    },
    terminated() { connection = undefined; },
  }).catch((error: unknown) => {
    connection = undefined;
    throw error;
  });
}

function uuidV7() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  const time = Date.now();
  const view = new DataView(bytes.buffer);
  view.setUint16(0, Math.floor(time / 2 ** 32));
  view.setUint32(2, time);
  bytes[6] = (bytes[6] & 15) | 112;
  bytes[8] = (bytes[8] & 63) | 128;
  const value = Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
  return [value.slice(0, 8), value.slice(8, 12), value.slice(12, 16), value.slice(16, 20), value.slice(20)].join("-");
}

const selectionKey = "selection";
const manifestKey = (staffId: string, showtimeId: string) => `${staffId}:${showtimeId}`;

export async function selection() {
  const value = await (await database()).get("meta", selectionKey);
  return value && "gate" in value ? value : undefined;
}

export async function selectGate(value: Selection) {
  await (await database()).put("meta", value, selectionKey);
}

export async function clearSelectionForNewStaff(staffId: string) {
  const tx = (await database()).transaction("meta", "readwrite");
  const stored = await tx.store.get(selectionKey);
  if (stored && "staff" in stored && stored.staff.id !== staffId) {
    await tx.store.delete(selectionKey);
  }
  await tx.done;
}

export async function deviceId() {
  const tx = (await database()).transaction("meta", "readwrite");
  const stored = await tx.store.get("device");
  const id = stored && "deviceId" in stored ? stored.deviceId : uuidV7();
  if (!stored) await tx.store.put({ deviceId: id }, "device");
  await tx.done;
  return id;
}

export async function readManifest(staffId: string, showtimeId: string) {
  return (await database()).get("manifest", manifestKey(staffId, showtimeId));
}

export async function saveManifest(staffId: string, manifest: Manifest) {
  const tx = (await database()).transaction(["manifest", "scans"], "readwrite");
  await tx.objectStore("manifest").put(manifest, manifestKey(staffId, manifest.showtimeId));

  // The earliest scan can arrive after this device has already synced its accepted scan.
  const store = tx.objectStore("scans");
  for (const scan of await store.index("byShowtime").getAll([staffId, manifest.showtimeId])) {
    if (scan.localOutcome !== "accepted" || scan.serverOutcome !== "accepted" || !scan.ticketId) continue;
    const ticket = manifest.tickets[scan.ticketId];
    if (ticket?.usedAt && Date.parse(ticket.usedAt) < Date.parse(scan.scannedAt)) {
      await store.put({ ...scan, serverOutcome: "already_used", firstScannedAt: ticket.usedAt, firstGate: ticket.usedGate });
    }
  }
  await tx.done;
}

export async function recordScan(
  manifest: Manifest, station: Selection, qr: string, claims: TicketClaims | null, scannedAt: string,
) {
  const tx = (await database()).transaction("scans", "readwrite");
  const { showtimeId } = manifest;
  const staffId = station.staff.id;
  const store = tx.store;
  const ticket = claims ? manifest.tickets[claims.tid] : undefined;
  const local = claims?.sid === showtimeId
    ? (await store.index("byTicket").getAll([staffId, showtimeId, claims.tid]))
      .filter((scan) => scan.localOutcome === "accepted")
      .sort((a, b) => a.scannedAt.localeCompare(b.scannedAt))[0]
    : undefined;
  const decision = decide(claims, showtimeId, ticket, local && {
    firstScannedAt: local.firstScannedAt ?? local.scannedAt, firstGate: local.firstGate ?? local.gate,
  });
  const first = decision.outcome === "already_used" ? decision.first : {};
  const scan: Scan = {
    scanId: uuidV7(),
    showtimeId,
    // Unverified input can be arbitrary text. Store a sentinel the server also rejects.
    qr: claims ? qr : "",
    ticketId: claims?.tid,
    code: ticket?.code,
    scannedAt,
    gate: station.gate,
    staffId,
    localOutcome: decision.outcome,
    syncState: "pending",
    ...first,
  };
  await store.add(scan);
  await tx.done;
  return { decision, ticket, scan };
}

export async function recentScans(staffId: string, showtimeId: string) {
  const tx = (await database()).transaction("scans");
  const range = IDBKeyRange.bound([staffId, showtimeId, ""], [staffId, showtimeId, "\uffff"]);
  let cursor = await tx.store.index("byRecent").openCursor(range, "prev");
  const scans: Scan[] = [];
  while (cursor && scans.length < 5) {
    scans.push(cursor.value);
    cursor = await cursor.continue();
  }
  await tx.done;
  return scans;
}

export async function pendingScans(staffId: string) {
  return (await database()).getAllFromIndex("scans", "bySync", [staffId, "pending"]);
}

export async function pendingCount(staffId: string) {
  return (await database()).countFromIndex("scans", "bySync", [staffId, "pending"]);
}

export async function saveScans(scans: Scan[]) {
  const tx = (await database()).transaction("scans", "readwrite");
  await Promise.all(scans.map((scan) => tx.store.put(scan)));
  await tx.done;
}
