import { cleanup, render, screen, within } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { BuyersTable, StatsKpis, TierTable } from "./stats";

afterEach(cleanup);

it("hiển thị mã đơn rút gọn bằng font đơn cách và giữ UUID đầy đủ trong title", () => {
  const orderId = "ab12cd34-5678-7abc-8def-0123456789ab";
  render(<BuyersTable buyers={[{
    orderId, buyerNameMasked: "N*** A.", buyerEmailMasked: "n***@example.com",
    itemsSummary: "2 × VIP", total: 200000, status: "paid", createdAt: "2026-12-09T04:00:00Z",
  }]} />);

  const order = screen.getByRole("cell", { name: "ORD-6789AB" });
  expect(order.getAttribute("title")).toBe(orderId);
  expect(order.classList.contains("font-mono")).toBe(true);
});

it("hiển thị số liệu theo hạng và cảnh báo E10", () => {
  render(<TierTable locked tiers={[{
    ticketTypeId: "vip", name: "VIP", price: 100000, total: 10,
    sold: 3, held: 2, remaining: 5, progressPct: 50,
  }]} />);
  const row = screen.getByRole("row", { name: /VIP/ });
  expect(within(row).getByText("100.000 đ")).toBeTruthy();
  expect(within(row).getByRole("progressbar").getAttribute("aria-valuenow")).toBe("50");
  expect(screen.getByText(/không giảm số lượng/i)).toBeTruthy();
});

it("hiển thị ghi chú hoàn tiền trong ô doanh thu", () => {
  const kpis = { revenue: 300000, ticketsSold: 3, ticketsHeld: 2, ticketsRemaining: 5, refundRequiredCount: 2 };
  const { rerender } = render(<StatsKpis kpis={kpis} />);
  expect(screen.getByText("300.000 đ")).toBeTruthy();
  expect(screen.getByText("2 đơn cần hoàn tiền")).toBeTruthy();
  rerender(<StatsKpis kpis={{ ...kpis, refundRequiredCount: 0 }} />);
  expect(screen.queryByText(/đơn cần hoàn tiền/)).toBeNull();
});
