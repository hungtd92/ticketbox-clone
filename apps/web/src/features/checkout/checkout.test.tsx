import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, expect, test, vi } from "vitest";
import { CountdownBanner } from "@ticketbox/ui/countdown-banner";
import { QuantityStepper } from "@ticketbox/ui/quantity-stepper";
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
