import { describe, expect, it, vi } from "vitest";
import { applyResults, isConflict, uploadPending } from "./sync";
import type { Scan } from "./db";

const scan = (index: number): Scan => ({
  scanId: String(index).padStart(4, "0"), showtimeId: "show", staffId: "staff",
  qr: "test", scannedAt: "2026-12-09T12:00:00Z", gate: "A", localOutcome: "accepted", syncState: "pending",
});

describe("sync", () => {
  it("E8 marks a locally accepted scan as a conflict and keeps first scan details", () => {
    const first = { firstScannedAt: "2026-12-09T11:00:00Z", firstGate: "B" };
    const [updated] = applyResults([scan(0)], [{ scanId: scan(0).scanId, outcome: "already_used", ...first }]);
    expect(updated).toMatchObject({ syncState: "synced", serverOutcome: "already_used", ...first });
    expect(isConflict(updated)).toBe(true);
  });

  it("splits batches at 500 and keeps the original gate", async () => {
    const scans = Array.from({ length: 502 }, (_, i) => scan(i));
    scans[501].gate = "B";
    const submit = vi.fn(async (_gate: string, batch: Scan[]) => batch.map(({ scanId }) => ({ scanId, outcome: "accepted" as const })));
    const save = vi.fn(async () => {});
    await uploadPending(scans, submit, save);
    expect(submit.mock.calls.map(([gate, batch]) => [gate, batch.length])).toEqual([["A", 500], ["A", 1], ["B", 1]]);
    expect(save).toHaveBeenCalledTimes(3);
  });

  it("keeps the failed batch pending when connectivity drops after the first batch", async () => {
    const scans = Array.from({ length: 501 }, (_, i) => scan(i));
    const submit = vi.fn(async (_gate: string, batch: Scan[]) => batch.map(({ scanId }) => ({ scanId, outcome: "accepted" as const })))
      .mockImplementationOnce(async (_gate, batch) => batch.map(({ scanId }) => ({ scanId, outcome: "accepted" })))
      .mockRejectedValueOnce(new TypeError("Network failure"));
    const save = vi.fn<(_scans: Scan[]) => Promise<void>>().mockResolvedValue(undefined);
    await expect(uploadPending(scans, submit, save)).rejects.toThrow("Network failure");
    expect(save).toHaveBeenCalledTimes(1);
    expect(save.mock.calls[0][0]).toHaveLength(500);
    expect(scans[500].syncState).toBe("pending");
  });
});
