import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { EventCard, EventResultsState } from "./event-card";

afterEach(cleanup);

const event = {
  slug: "dem-nhac",
  title: "Đêm nhạc",
  city: "Hà Nội",
  category: "Nhạc sống",
  nextShowtimeAt: "2026-12-20T12:30:00Z",
  coverUrl: null,
};

it.each([
  ["upcoming_sale", "Mở bán 19/12"],
  ["on_sale", "Đang mở bán"],
  ["sale_ended", "Đã đóng bán"],
] as const)("hiển thị thẻ sự kiện ở trạng thái %s", (saleStatus, label) => {
  render(<EventCard event={{ ...event, saleStatus, saleStartsAt: "2026-12-19T12:30:00Z" }} />);
  expect(screen.getByText(label)).toBeTruthy();
  expect(screen.getByRole("link").getAttribute("href")).toBe("/events/dem-nhac");
});

it("hiển thị trạng thái rỗng", () => {
  render(<EventResultsState state="empty" />);
  expect(screen.getByText("Chưa có sự kiện phù hợp")).toBeTruthy();
});

it("hiển thị lỗi tải danh sách", () => {
  render(<EventResultsState state="error" />);
  expect(screen.getByRole("alert").textContent).toContain("Không thể tải danh sách sự kiện");
});

it("ưu tiên Hết vé và hiển thị giá miễn phí cùng ảnh thay thế", () => {
  render(<EventCard event={{ ...event, saleStatus: "on_sale", soldOut: true, minPrice: 0 }} />);
  expect(screen.getByText("Hết vé")).toBeTruthy();
  expect(screen.queryByText("Đang mở bán")).toBeNull();
  expect(screen.getByText("Miễn phí")).toBeTruthy();
  expect(screen.getByText("Chưa có ảnh bìa")).toBeTruthy();
});
