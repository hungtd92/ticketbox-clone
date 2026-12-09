import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { ReviewPage } from "../features/admin/review";
import { AdminShell } from "../features/admin/shell";
import { OrganizerShell } from "../features/organizer/shell";
import { Providers } from "./providers";

const { get, review, route, session } = vi.hoisted(() => ({
  get: vi.fn(), review: vi.fn(), route: { path: "" }, session: { role: "" },
}));
vi.mock("next/navigation", () => ({ usePathname: () => route.path }));
vi.mock("../lib/auth", () => ({
  useSession: () => ({ data: { accessToken: "token", user: { id: "user", role: session.role } } }),
}));
vi.mock("../lib/api", () => ({ api: { GET: get, POST: review } }));

afterEach(() => {
  cleanup();
  vi.resetAllMocks();
});

it("đánh dấu trang hiện tại và giữ đích Hạng vé trên dashboard BTC", () => {
  route.path = "/org/showtimes/suat-dien/stats";
  session.role = "organizer";
  render(<OrganizerShell>Nội dung BTC</OrganizerShell>);
  const menu = within(screen.getByRole("navigation", { name: "Ban tổ chức" }));
  expect(menu.getByRole("link", { name: "Dashboard suất diễn" }).getAttribute("aria-current")).toBe("page");
  expect(menu.getByRole("link", { name: "Hạng vé" }).getAttribute("href")).toBe(route.path + "#ticket-tiers");
  expect(menu.getByRole("link", { name: "Staff check-in · V2" }).getAttribute("aria-disabled")).toBe("true");
  expect(menu.getByRole("link", { name: "Staff check-in · V2" }).hasAttribute("href")).toBe(false);
});

it("dùng danh sách chờ thật của hai truy vấn để hiển thị badge và đánh dấu trang Admin", async () => {
  route.path = "/admin/organizers";
  session.role = "admin";
  get.mockImplementation((path) => ({
    data: path.endsWith("/organizers")
      ? [{ id: "btc-1", name: "Ban tổ chức A", submittedAt: "2026-12-08T00:00:00Z" }]
      : [],
  }));
  render(<Providers><AdminShell>Nội dung Admin</AdminShell></Providers>);
  const menu = within(screen.getByRole("navigation", { name: "Quản trị" }));
  expect((await menu.findByRole("link", { name: "Duyệt ban tổ chức 1" })).getAttribute("aria-current")).toBe("page");
  expect(await menu.findByRole("link", { name: "Duyệt sự kiện 0" })).toBeTruthy();
  expect(menu.getByRole("link", { name: "Người dùng · V2" }).getAttribute("aria-disabled")).toBe("true");
});

it("báo lỗi ngay tại ô ghi chú khi từ chối với nội dung chỉ có khoảng trắng", async () => {
  route.path = "/admin/organizers";
  session.role = "admin";
  get.mockImplementation((path) => ({
    data: path.endsWith("/organizers")
      ? [{ id: "btc-1", name: "Ban tổ chức A", submittedAt: "2026-12-08T00:00:00Z" }]
      : [],
  }));
  render(<Providers><AdminShell><ReviewPage target="organizers" /></AdminShell></Providers>);
  const note = await screen.findByRole("textbox", { name: "Ghi chú (bắt buộc khi từ chối)" });
  fireEvent.change(note, { target: { value: "   " } });
  fireEvent.click(screen.getByRole("button", { name: "Từ chối" }));
  expect(note.getAttribute("aria-invalid")).toBe("true");
  expect(document.getElementById(note.getAttribute("aria-describedby")!)?.textContent).toBe("Nhập ghi chú từ 1 đến 1.000 ký tự.");
  expect(review).not.toHaveBeenCalled();
});
