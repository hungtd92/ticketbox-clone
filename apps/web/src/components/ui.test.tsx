import { colors } from "@ticketbox/config/tailwind.preset";
import { Badge } from "@ticketbox/ui/badge";
import { Button } from "@ticketbox/ui/button";
import { Card } from "@ticketbox/ui/card";
import { Chip } from "@ticketbox/ui/chip";
import { CountdownBanner } from "@ticketbox/ui/countdown-banner";
import { Field } from "@ticketbox/ui/field";
import { Icon } from "@ticketbox/ui/icon";
import { ImagePlaceholder } from "@ticketbox/ui/image-placeholder";
import { ProgressBar } from "@ticketbox/ui/progress-bar";
import { QuantityStepper } from "@ticketbox/ui/quantity-stepper";
import { Stat } from "@ticketbox/ui/stat";
import { Tabs } from "@ticketbox/ui/tabs";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";

afterEach(cleanup);

function luminance(hex: string) {
  const channels = [1, 3, 5].map((offset) => {
    const channel = Number.parseInt(hex.slice(offset, offset + 2), 16) / 255;
    return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
}

describe("UI_SPEC 1.1", () => {
  it.each([
    ["ink / background", colors.ink.DEFAULT, colors.background],
    ["muted / background", colors.muted, colors.background],
    ["ink / primary-soft", colors.ink.DEFAULT, colors.primary.soft],
    ["muted / primary-soft", colors.muted, colors.primary.soft],
    ["white / primary", colors.surface, colors.primary.DEFAULT],
    ["white / primary-container", colors.surface, colors.primary.container],
    ["success", colors.success.ink, colors.success.container],
    ["warning", colors.warning.ink, colors.warning.container],
    ["error", colors.error.ink, colors.error.container],
  ])("%s reaches 4.5:1", (_, foreground, background) => {
    const [a, b] = [luminance(foreground), luminance(background)];
    expect((Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05)).toBeGreaterThanOrEqual(4.5);
  });
});

it.each([
  ["primary", "bg-primary"],
  ["secondary", "border-border-strong"],
  ["danger-outline", "border-error"],
  ["success", "bg-success"],
] as const)("Button %s keeps its name and disables activation", (variant, style) => {
  const click = vi.fn();
  render(<Button variant={variant} disabled onClick={click}>Xác nhận</Button>);
  const button = screen.getByRole<HTMLButtonElement>("button", { name: "Xác nhận" });
  expect(button.classList).toContain(style);
  expect(button.classList).toContain("min-w-target");
  expect(button.classList).toContain("min-h-target");
  expect(button.disabled).toBe(true);
  fireEvent.click(button);
  expect(click).not.toHaveBeenCalled();
});

it.each([
  ["success", "bg-success-container"], ["warning", "bg-warning-container"],
  ["error", "bg-error-container"], ["status", "bg-primary-soft"],
  ["numeric", "tabular-nums"],
] as const)("Badge %s preserves readable content", (variant, style) => {
  render(<Badge variant={variant}>3</Badge>);
  expect(screen.getByText("3").classList).toContain(style);
});

it.each([
  ["interactive", "aspect-[4/3]", "rounded-lg"],
  ["elevated", "shadow-floating", "rounded-xl"],
] as const)("Card %s applies the design tokens", (variant, style, radius) => {
  render(<Card variant={variant} role="region" aria-label="Vé" />);
  const card = screen.getByRole("region", { name: "Vé" });
  expect(card.classList).toContain(style);
  expect(card.classList).toContain(radius);
});

it.each(["input", "select", "textarea"] as const)("Field %s exposes label and error", (as) => {
  render(<Field as={as} id="name" label="Tên" error="Bắt buộc" aria-describedby="hint" disabled />);
  const field = screen.getByLabelText("Tên");
  expect(field.tagName).toBe(as.toUpperCase());
  expect(field.hasAttribute("disabled")).toBe(true);
  expect(field.getAttribute("aria-invalid")).toBe("true");
  expect(field.getAttribute("aria-describedby")).toBe("hint name-error");
  expect(field.classList).toContain("border-error");
  expect(screen.getByText("Bắt buộc").id).toBe("name-error");
});

it("Chip exposes filter selection and supports input and icon variants", () => {
  render(<>
    <Chip selected>Nhạc sống</Chip>
    <Chip>Hội thảo</Chip>
    <Chip variant="input" icon={<Icon name="close" />} disabled>Xóa Hà Nội</Chip>
    <Chip variant="with-icon" icon={<Icon name="search" />}>Tìm</Chip>
  </>);
  expect(screen.getByRole("button", { name: "Nhạc sống", pressed: true }).classList).toContain("bg-ink");
  expect(screen.getByRole("button", { name: "Hội thảo", pressed: false })).toBeTruthy();
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Xóa Hà Nội" }).disabled).toBe(true);
  expect(screen.getByRole("button", { name: "Tìm" }).getAttribute("aria-pressed")).toBeNull();
});

it("QuantityStepper respects sold-out state and quantity limits", () => {
  const change = vi.fn();
  const { rerender } = render(<QuantityStepper name="VIP" value={0} max={2} onChange={change} />);
  const minus = screen.getByRole<HTMLButtonElement>("button", { name: "Giảm số lượng VIP" });
  const plus = screen.getByRole<HTMLButtonElement>("button", { name: "Tăng số lượng VIP" });
  expect(minus.disabled).toBe(true);
  expect(plus.classList).toContain("size-target");
  fireEvent.click(plus);
  expect(change).toHaveBeenCalledWith(1);
  rerender(<QuantityStepper name="VIP" value={2} max={2} onChange={change} />);
  expect(plus.disabled).toBe(true);
  expect(screen.getByLabelText("Số lượng VIP").textContent).toBe("2");
  fireEvent.click(minus);
  expect(change).toHaveBeenCalledTimes(2);
  rerender(<QuantityStepper name="VIP" value={1} max={2} disabled onChange={change} />);
  expect(minus.disabled && plus.disabled).toBe(true);
});

it("Tabs wrap focus and link the active tab and panel", () => {
  function Example() {
    const [value, select] = useState<"next" | "past">("next");
    return <Tabs label="Vé" options={[{ value: "next", label: "Sắp tới" }, { value: "past", label: "Đã qua" }]}
      value={value} onChange={select}>{value}</Tabs>;
  }
  render(<Example />);
  expect(screen.getByRole("tablist", { name: "Vé" })).toBeTruthy();
  const first = screen.getByRole("tab", { selected: true });
  fireEvent.keyDown(first, { key: "ArrowLeft" });
  const last = screen.getByRole("tab", { name: "Đã qua", selected: true });
  expect(document.activeElement).toBe(last);
  expect(first.tabIndex).toBe(-1);
  expect(last.getAttribute("aria-controls")).toBe(screen.getByRole("tabpanel", { name: "Đã qua" }).id);
  fireEvent.keyDown(last, { key: "Home" });
  expect(document.activeElement).toBe(first);
  fireEvent.keyDown(first, { key: "End" });
  expect(document.activeElement).toBe(last);
});

it("Stat shows its label, value and optional note", () => {
  render(<Stat label="Vé đã bán" value="2.520" note="Trong tháng" />);
  expect(screen.getByText("Vé đã bán")).toBeTruthy();
  expect(screen.getByText("2.520").classList).toContain("tabular-nums");
  expect(screen.getByText("Trong tháng")).toBeTruthy();
});

it("ProgressBar exposes a named percentage and clamps it to its range", () => {
  const { rerender } = render(<ProgressBar label="Đã bán" value={42} />);
  const progress = screen.getByRole("progressbar", { name: "Đã bán" });
  expect(progress.getAttribute("aria-valuenow")).toBe("42");
  expect(progress.getAttribute("aria-valuemin")).toBe("0");
  expect(progress.getAttribute("aria-valuemax")).toBe("100");
  rerender(<ProgressBar label="Đã bán" value={120} />);
  expect(progress.getAttribute("aria-valuenow")).toBe("100");
});

it("CountdownBanner starts using danger below one minute", () => {
  const { container, rerender } = render(<CountdownBanner seconds={60} />);
  const timer = screen.getByRole("timer");
  expect(timer.classList).toContain("font-mono");
  expect(timer.textContent).toBe("01:00");
  expect(container.firstElementChild?.classList).toContain("bg-warning-container");
  rerender(<CountdownBanner seconds={59} />);
  expect(timer.textContent).toBe("00:59");
  expect(container.firstElementChild?.classList).toContain("bg-error-container");
});

it("ImagePlaceholder uses the secondary surface and readable fallback text", () => {
  render(<ImagePlaceholder />);
  expect(screen.getByText("Chưa có ảnh bìa").classList).toContain("bg-surface-container-low");
});

it("Icon is decorative by default and can expose an accessible name", () => {
  render(<><Icon name="search" /><Icon name="info" label="Thông tin" /></>);
  expect(screen.getByText("search").getAttribute("aria-hidden")).toBe("true");
  expect(screen.getByRole("img", { name: "Thông tin" }).classList).toContain("material-symbols-outlined");
});
