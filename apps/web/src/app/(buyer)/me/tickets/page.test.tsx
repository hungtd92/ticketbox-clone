import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { Providers } from "../../../../components/providers";
import MyTicketsPage from "./page";

const { get, replace, session } = vi.hoisted(() => ({
  get: vi.fn(),
  replace: vi.fn(),
  session: vi.fn(),
}));
vi.mock("../../../../lib/api", () => ({ api: { GET: get } }));
vi.mock("../../../../lib/auth", () => ({ useSession: session }));
vi.mock("next/navigation", () => {
  const search = new URLSearchParams("paid=1&orderId=recent");
  const router = { replace };
  return { useRouter: () => router, useSearchParams: () => search };
});

beforeEach(() => {
  get.mockReset();
  replace.mockReset();
  session.mockReturnValue({ data: { user: { id: "buyer" }, accessToken: "test-session" } });
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

const ticket = {
  id: "new-ticket", showtimeId: "showtime", orderId: "recent", eventName: "Đêm nhạc",
  startsAt: "2027-11-20T12:30:00Z", venueName: "Hội trường",
  ticketTypeName: "Standard", code: "TBX-TABC-WXYZ-2468", status: "valid",
  qrPayload: "signed-ticket-fixture",
};

it("đợi vé của đúng đơn, rồi hiển thị mã QR và các nút bị tắt", async () => {
  vi.useFakeTimers();
  let available = false;
  get.mockImplementation((path, { params }) => Promise.resolve(path === "/api/v1/showtimes/{id}/event" ? { data: { category: "Nhạc sống" }, response: { status: 200 } } : {
    data: params.query.tab === "past" ? [] : [
      { ...ticket, id: "old-ticket", orderId: "old", eventName: "Sự kiện trước" },
      ...(available ? [ticket] : []),
    ],
  }));
  render(<Providers><MyTicketsPage /></Providers>);
  await act(async () => { await vi.advanceTimersByTimeAsync(100); });
  expect(screen.getByRole("status").textContent).toContain("Đang phát hành vé…");
  expect(screen.queryByText("Đêm nhạc")).toBeNull();

  available = true;
  await act(async () => { await vi.advanceTimersByTimeAsync(2_100); });
  expect(screen.getByText("Đêm nhạc")).toBeTruthy();
  expect(screen.getAllByTitle("Mã QR vé")).toHaveLength(2);
  const [download] = screen.getAllByRole<HTMLButtonElement>("button", { name: "Tải vé (PDF) · V2" });
  expect(download.disabled).toBe(true);
  expect(screen.getByRole("status").textContent).toContain("Bạn có thể xem vé");
});

it("dừng tự làm mới sau 30 giây", async () => {
  vi.useFakeTimers();
  get.mockResolvedValue({ data: [] });
  render(<Providers><MyTicketsPage /></Providers>);
  for (let interval = 0; interval < 16; interval++) {
    await act(async () => { await vi.advanceTimersByTimeAsync(2_000); });
  }
  expect(screen.getByRole("status").textContent).toContain("Vui lòng tải lại trang");
  const calls = get.mock.calls.length;
  await act(async () => { await vi.advanceTimersByTimeAsync(10_000); });
  expect(get).toHaveBeenCalledTimes(calls);
});

it("chuyển sang đăng nhập và giữ lại liên kết của đơn", () => {
  session.mockReturnValue({ data: null });
  render(<Providers><MyTicketsPage /></Providers>);
  expect(replace).toHaveBeenCalledWith("/login?next=%2Fme%2Ftickets%3Fpaid%3D1%26orderId%3Drecent");
  expect(get).not.toHaveBeenCalled();
});

it("hiển thị badge theo trạng thái, danh mục và tắt cả hai tính năng V2/V3", async () => {
  get.mockImplementation((path, { params }) => Promise.resolve(path === "/api/v1/showtimes/{id}/event"
    ? { data: { category: "Nhạc sống" }, response: { status: 200 } }
    : { data: params.query.tab === "past" ? [] : ["valid", "used", "transferred", "void"].map((status) => ({ ...ticket, id: status, status })) }));
  render(<Providers><MyTicketsPage /></Providers>);
  expect(await screen.findByText("Hợp lệ")).toBeTruthy();
  expect(screen.getByText("Đã dùng")).toBeTruthy();
  expect(screen.getByText("Đã chuyển")).toBeTruthy();
  expect(screen.getByText("Đã hủy")).toBeTruthy();
  expect(await screen.findAllByText("Nhạc sống")).toHaveLength(4);
  for (const button of screen.getAllByRole<HTMLButtonElement>("button", { name: /Tải vé|Tặng vé/ })) {
    expect(button.disabled).toBe(true);
  }
});
