import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { Providers } from "../../components/providers";
import HomePage from "./page";

const { get } = vi.hoisted(() => ({ get: vi.fn() }));

vi.mock("@ticketbox/api-client", () => ({
  createApiClient: () => ({ GET: get }),
}));

beforeEach(() => get.mockReset());
afterEach(cleanup);

describe("Trang chủ", () => {
  it("hiển thị backend đang hoạt động khi /healthz trả 200", async () => {
    get.mockResolvedValue({ response: { ok: true } });
    render(<Providers><HomePage /></Providers>);

    expect(await screen.findByText("Backend đang hoạt động")).toBeTruthy();
    expect(get).toHaveBeenCalledWith("/healthz", { signal: expect.any(AbortSignal) });
  });

  it("hiển thị lỗi khi backend báo không sẵn sàng", async () => {
    get.mockResolvedValue({ response: { ok: false } });
    render(<Providers><HomePage /></Providers>);

    expect(await screen.findByText("Backend không khả dụng")).toBeTruthy();
  });
});
