import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { SiteFooter } from "./footer";
import { SiteHeader } from "./header";

const navigation = vi.hoisted(() => ({ push: vi.fn(), params: new URLSearchParams() }));
const auth = vi.hoisted(() => ({
  session: null as { user: { name?: string; email: string; role: string } } | null,
  signOut: vi.fn(),
}));

vi.mock("next/navigation", () => ({
  usePathname: () => "/",
  useRouter: () => ({ push: navigation.push }),
  useSearchParams: () => navigation.params,
}));
vi.mock("../lib/auth", () => ({
  useSession: () => ({ data: auth.session }),
  useSignOut: () => ({ mutate: auth.signOut }),
}));

beforeEach(() => {
  navigation.push.mockClear();
  navigation.params = new URLSearchParams();
  auth.session = null;
  auth.signOut.mockClear();
});
afterEach(cleanup);

it.each([
  ["Hà Nội", "/search?q=nh%E1%BA%A1c+s%E1%BB%91ng&city=H%C3%A0+N%E1%BB%99i"],
  ["", "/search?q=nh%E1%BA%A1c+s%E1%BB%91ng"],
])("gửi tìm kiếm với lựa chọn thành phố %s", (city, href) => {
  render(<SiteHeader />);
  const form = within(screen.getByRole("search"));
  fireEvent.change(form.getByRole("searchbox"), { target: { value: " nhạc sống " } });
  fireEvent.change(form.getByRole("combobox", { name: "Thành phố" }), { target: { value: city } });
  fireEvent.click(form.getByRole("button", { name: "Tìm kiếm" }));
  expect(navigation.push).toHaveBeenCalledWith(href);
});

it("hiện nút đăng nhập và link vé có URL quay về cho khách", () => {
  render(<SiteHeader />);
  expect(screen.getByRole("link", { name: "Đăng nhập" }).getAttribute("href")).toBe("/login");
  expect(screen.getByRole("link", { name: "Vé của tôi" }).getAttribute("href")).toBe("/login?next=/me/tickets");
});

it("hiện chip theo tên và menu đóng bằng Esc, trả focus về chip", () => {
  auth.session = { user: { name: "An", email: "private@example.test", role: "buyer" } };
  render(<SiteHeader />);
  const chip = screen.getByRole("button", { name: "An" });
  expect(screen.queryByRole("link", { name: "Đăng nhập" })).toBeNull();
  expect(chip.getAttribute("aria-expanded")).toBe("false");
  chip.focus();
  // Trình duyệt phát click với detail = 0 khi Enter kích hoạt button.
  fireEvent.click(chip, { detail: 0 });
  expect(chip.getAttribute("aria-expanded")).toBe("true");
  const signOut = screen.getByRole("button", { name: "Đăng xuất" });
  signOut.focus();
  fireEvent.keyDown(signOut, { key: "Escape" });
  expect(screen.queryByRole("button", { name: "Đăng xuất" })).toBeNull();
  expect(chip.getAttribute("aria-expanded")).toBe("false");
  expect(document.activeElement).toBe(chip);
  expect(screen.queryByText("private@example.test")).toBeNull();
});

it("dùng chữ đầu email và nhãn Tài khoản khi chưa có tên", () => {
  auth.session = { user: { email: "buyer@example.test", role: "buyer" } };
  render(<SiteHeader />);
  const chip = screen.getByRole("button", { name: "Tài khoản" });
  expect(within(chip).getByText("B")).toBeTruthy();
  expect(screen.queryByText("buyer@example.test")).toBeNull();
  fireEvent.click(chip);
  fireEvent.click(screen.getByRole("button", { name: "Đăng xuất" }));
  expect(auth.signOut).toHaveBeenCalledOnce();
});

it("đánh dấu đúng danh mục và giữ các bộ lọc khi đổi danh mục", () => {
  navigation.params = new URLSearchParams({ category: "Kịch nói", city: "Hà Nội" });
  render(<SiteHeader />);
  const categories = within(screen.getByRole("navigation", { name: "Danh mục" }));
  const drama = categories.getByRole("link", { name: "Sân khấu & kịch" });
  const all = categories.getByRole("link", { name: "Tất cả" });
  expect(drama.getAttribute("aria-current")).toBe("page");
  expect(all.hasAttribute("aria-current")).toBe(false);
  expect(all.getAttribute("href")).toBe("/?city=H%C3%A0+N%E1%BB%99i");
});

it("header minimal hiển thị logo và thông tin suất", () => {
  render(<SiteHeader variant="minimal" showtime="Suất 19:30" />);
  expect(screen.getByRole("link", { name: "VéHub" }).getAttribute("href")).toBe("/");
  expect(screen.getByText("Suất 19:30")).toBeTruthy();
  expect(screen.queryByRole("search")).toBeNull();
});

it("footer hiển thị thông tin và các nhãn chính sách dạng văn bản", () => {
  render(<SiteFooter />);
  const footer = within(screen.getByRole("contentinfo"));
  expect(footer.getByText("VéHub — dự án học tập, không bán vé thật")).toBeTruthy();
  expect(footer.getAllByRole("listitem").map((item) => item.textContent)).toEqual([
    "Điều khoản", "Chính sách hoàn vé", "Liên hệ",
  ]);
  expect(footer.queryByRole("link")).toBeNull();
});
