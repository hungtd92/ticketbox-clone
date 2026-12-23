import { expect, it, vi } from "vitest";
import { loadEventDetail, loadEventPage } from "./catalog-api";

const { get, headers } = vi.hoisted(() => ({ get: vi.fn(), headers: vi.fn() }));
vi.mock("@ticketbox/api-client", () => ({ createApiClient: () => ({ GET: get }) }));
vi.mock("next/headers", () => ({ headers }));
vi.mock("next/cache", () => ({ unstable_cache: (load: () => unknown) => load }));

it("forwards only the current XFF chain on list and detail cache misses", async () => {
  get.mockResolvedValue({ data: {}, response: { status: 200 } });
  for (const ip of ["198.51.100.1, 203.0.113.2", "203.0.113.3", ""]) {
    headers.mockResolvedValue(new Headers({ "x-forwarded-for": ip, cookie: "private" }));
    await loadEventPage({});
    await loadEventDetail("concert");
    const expected = ip ? { "X-Forwarded-For": ip } : {};
    expect(get.mock.calls.slice(-2).map(([, opts]) => opts.headers)).toEqual([expected, expected]);
  }
});
