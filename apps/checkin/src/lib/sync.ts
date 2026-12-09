import type { components } from "@ticketbox/api-client";
import { api, authorized, ApiProblem } from "./api";
import { deviceId, pendingScans, readManifest, saveManifest, saveScans, type Manifest, type Scan } from "./db";

type Api = components["schemas"];
type Submit = (gate: string, batch: Scan[]) => Promise<Api["CheckinScanResult"][]>;

export function applyResults(batch: Scan[], results: Api["CheckinScanResult"][]): Scan[] {
  const byId = new Map(results.map((result) => [result.scanId, result]));
  return batch.flatMap((scan) => {
    const result = byId.get(scan.scanId);
    return result ? [{
      ...scan,
      syncState: "synced",
      serverOutcome: result.outcome,
      firstScannedAt: result.firstScannedAt ?? scan.firstScannedAt,
      firstGate: result.firstGate ?? scan.firstGate,
    }] : [];
  });
}

export function isConflict(scan: Scan) {
  return scan.localOutcome === "accepted" && scan.serverOutcome === "already_used";
}

export async function uploadPending(scans: Scan[], submit: Submit, save: typeof saveScans) {
  const byGate = new Map<string, Scan[]>();
  for (const scan of scans) {
    const batch = byGate.get(scan.gate) ?? [];
    batch.push(scan);
    byGate.set(scan.gate, batch);
  }
  for (const [gate, pending] of byGate) {
    pending.sort((a, b) => a.scannedAt.localeCompare(b.scannedAt) || a.scanId.localeCompare(b.scanId));
    for (let start = 0; start < pending.length; start += 500) {
      const batch = pending.slice(start, start + 500);
      const results = await submit(gate, batch);
      await save(applyResults(batch, results));
    }
  }
}

export async function downloadManifest(staffId: string, showtime: Api["CheckinShowtime"]) {
  const previous = await readManifest(staffId, showtime.showtimeId);
  const { data, response } = await authorized(staffId, (headers) => api.GET("/api/v1/checkin/showtimes/{id}/manifest", {
    params: { path: { id: showtime.showtimeId }, header: { "If-None-Match": previous?.etag } },
    headers,
    cache: "no-store",
  }));
  if (response.status === 304 && previous) return previous;
  if (!data) throw new ApiProblem();
  const manifest: Manifest = {
    showtimeId: showtime.showtimeId,
    eventTitle: showtime.eventTitle,
    startsAt: showtime.startsAt,
    venueName: showtime.venueName,
    qrKey: data.qrKey,
    etag: response.headers.get("ETag") ?? undefined,
    downloadedAt: new Date().toISOString(),
    tickets: Object.fromEntries(data.tickets.map((ticket) => [ticket.ticketId, ticket])),
  };
  await saveManifest(staffId, manifest);
  return manifest;
}

const syncing = new Map<string, Promise<Manifest>>();

export function sync(staffId: string, showtime: Api["CheckinShowtime"]) {
  const key = `${staffId}:${showtime.showtimeId}`;
  const existing = syncing.get(key);
  if (existing) return existing;
  async function run() {
    const device = await deviceId();
    const pending = await pendingScans(staffId);
    const perShowtime = new Map<string, Scan[]>();
    for (const scan of pending) {
      const batch = perShowtime.get(scan.showtimeId) ?? [];
      batch.push(scan);
      perShowtime.set(scan.showtimeId, batch);
    }
    for (const [id, scans] of perShowtime) {
      let denied = false;
      await uploadPending(scans, async (gate, batch) => {
        if (denied) return [];
        const { data, response } = await authorized(staffId, (headers) => api.POST("/api/v1/checkin/scans", {
          headers,
          params: { header: { "Idempotency-Key": batch[0].scanId } },
          body: {
            gate,
            deviceId: device,
            scans: batch.map(({ scanId, showtimeId, qr, scannedAt }) => ({ scanId, showtimeId, qr, scannedAt })),
          },
        }));
        if (response.status === 404) {
          // A past assignment can disappear while a device is offline. Keep those scans queued.
          denied = true;
          return [];
        }
        if (!data) throw new ApiProblem();
        return data.results;
      }, saveScans);
      if (id !== showtime.showtimeId && !denied) {
        const other = await readManifest(staffId, id);
        if (other) await downloadManifest(staffId, other);
      }
    }
    return downloadManifest(staffId, showtime);
  }
  const job = (async () => navigator.locks ? await navigator.locks.request(`checkin-sync:${staffId}`, run) : await run())()
    .finally(() => { syncing.delete(key); });
  syncing.set(key, job);
  return job;
}
