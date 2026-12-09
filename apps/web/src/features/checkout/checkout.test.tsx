import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import { CountdownBanner } from "@ticketbox/ui/countdown-banner";
import { QuantityStepper } from "@ticketbox/ui/quantity-stepper";
import { PurchaseSteps } from "../../components/header";
import { BookingSummary, TicketTierRow } from "../catalog/showtime-picker";
import { HoldReference, PaymentMethods } from "./checkout-details";
import { ApiProblem } from "../../lib/problem";
import { remainingSeconds, resultState } from "./model";

afterEach(cleanup);

test("E6 stepper respects the limit, and disables both controls when sold out", () => {
  const onChange = vi.fn();
  const { rerender } = render(<QuantityStepper name="VIP" value={1} max={2} onChange={onChange} />);
  const increase = screen.getByRole<HTMLButtonElement>("button", { name: "Tăng số lượng VIP" });
  const decrease = screen.getByRole<HTMLButtonElement>("button", { name: "Giảm số lượng VIP" });
  fireEvent.click(increase);
  expect(onChange).toHaveBeenCalledWith(2);
  rerender(<QuantityStepper name="VIP" value={2} max={2} onChange={onChange} />);
  expect(increase.disabled).toBe(true);
  expect(decrease.disabled).toBe(false);
  rerender(<QuantityStepper name="VIP" value={0} max={0} disabled onChange={onChange} />);
  expect(increase.disabled && decrease.disabled).toBe(true);
});

test("F2 countdown uses the server offset, changes colour and stops at zero", () => {
  const expires = "2026-12-08T00:01:00Z";
  const start = Date.parse("2026-12-08T00:00:10Z");
  const { rerender, container } = render(<CountdownBanner seconds={remainingSeconds(expires, -10_000, start)} />);
  expect(screen.getByRole("timer").textContent).toBe("01:00");
  expect(container.firstElementChild?.classList.contains("bg-warning-container")).toBe(true);
  rerender(<CountdownBanner seconds={remainingSeconds(expires, -10_000, start + 1_000)} />);
  expect(screen.getByRole("timer").textContent).toBe("00:59");
  expect(container.firstElementChild?.classList.contains("bg-error-container")).toBe(true);
  rerender(<CountdownBanner seconds={remainingSeconds(expires, -10_000, start + 65_000)} />);
  expect(screen.getByRole("timer").textContent).toBe("00:00");
  expect(screen.getByText("Thời gian giữ vé đã hết.")).toBeTruthy();
});

test.each([
  ["sold_out", "Hạng vé bạn chọn đã hết."],
  ["sale_not_open", "ngoài giờ mở bán"],
  ["limit_exceeded", "vượt quá giới hạn"],
  ["hold_expired", "Thời gian giữ vé đã hết"],
  ["hold_active_exists", "Bạn đang giữ vé cho suất này"],
])("translates %s", (code, message) => {
  const problem = new ApiProblem({ code, holdId: "owned" });
  expect(problem.message).toContain(message);
  expect(problem.holdId).toBe("owned");
});

test("result stops polling at the timeout or at each terminal state", () => {
  expect(resultState("pending", false)).toBe("poll");
  expect(resultState("pending", true)).toBe("timeout");
  expect(resultState("paid", false)).toBe("tickets");
  expect(resultState("expired", false)).toContain("hết hạn");
  expect(resultState("cancelled", false)).toContain("huỷ");
  expect(resultState("refund_required", false)).toContain("sẽ được hoàn tiền");
  expect(resultState("refunded", false)).toContain("đã được hoàn tiền");
});

test("Đơn của bạn hiển thị số lượng, tổng tiền và chỉ cho mua khi đã chọn vé", () => {
  const onBuy = vi.fn();
  const { rerender } = render(<BookingSummary items={[]} count={0} limit={4} total={0} disabled={false} onBuy={onBuy} />);
  const buy = screen.getByRole<HTMLButtonElement>("button", { name: "Mua vé" });
  expect(screen.getByText("0 / 4 vé")).toBeTruthy();
  expect(buy.disabled).toBe(true);
  rerender(<BookingSummary items={[{ ticketTypeId: "tier", name: "VIP", qty: 2, price: 125_000 }]}
    count={2} limit={4} total={250_000} disabled={false} onBuy={onBuy} />);
  expect(screen.getByText("2 / 4 vé")).toBeTruthy();
  expect(screen.getByText("Tổng cộng").parentElement?.textContent).toContain("250.000 đ");
  expect(buy.disabled).toBe(false);
  fireEvent.click(buy);
  expect(onBuy).toHaveBeenCalledOnce();
});

test("E6 hạng hết vé hiển thị trạng thái và tắt cả hai nút", () => {
  render(<table><tbody><TicketTierRow ticket={{ ticketTypeId: "tier", name: "VIP", description: "Gần sân khấu",
    saleStatus: "sold_out", price: 200_000, remaining: 0, maxPerOrder: 4 }}
    value={0} max={0} disabled={false} onChange={vi.fn()} /></tbody></table>);
  const row = within(screen.getByRole("row"));
  expect(row.getByText("Hết vé")).toBeTruthy();
  expect(row.getByText("Gần sân khấu")).toBeTruthy();
  for (const button of row.getAllByRole<HTMLButtonElement>("button")) expect(button.disabled).toBe(true);
});

test.each([[2, "Thông tin & thanh toán"], [3, "Nhận vé"]] as const)("đánh dấu bước %i và hiện nhãn di động", (step, label) => {
  render(<PurchaseSteps step={step} />);
  const list = screen.getByRole("list", { name: "Các bước mua vé" });
  expect(list.querySelector('[aria-current="step"]')?.textContent).toContain(label);
  expect(screen.getByText(`Bước ${step}/3`)).toBeTruthy();
});

test("mã giữ chỗ rút gọn và chỉ có cổng thử nghiệm được chọn", () => {
  const holdId = "8f29a030-67b5-7522-ad45-9ef39fd98270";
  render(<><HoldReference holdId={holdId} /><PaymentMethods /></>);
  expect(screen.getByText("HLD-D98270").getAttribute("title")).toBe(holdId);
  expect(screen.getByRole<HTMLInputElement>("radio", { name: "Cổng thanh toán thử nghiệm" }).checked).toBe(true);
  expect(screen.getByRole<HTMLInputElement>("radio", { name: /VNPay/ }).disabled).toBe(true);
});
