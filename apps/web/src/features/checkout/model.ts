import type { components } from "@ticketbox/api-client";

export function remainingSeconds(expiresAt: string, offset: number, now: number) {
  return Math.max(0, Math.ceil((Date.parse(expiresAt) - now - offset) / 1_000));
}

type OrderStatus = components["schemas"]["OrderResult"]["status"];

export function resultState(status: OrderStatus, timedOut: boolean) {
  switch (status) {
    case "pending":
      return timedOut ? "timeout" : "poll";
    case "paid":
      return "tickets";
    case "expired":
      return "Đơn hàng đã hết hạn.";
    case "cancelled":
      return "Đơn hàng đã bị huỷ.";
    case "refund_required":
      return "Rất tiếc, vé đã hết trong lúc thanh toán. Đơn của bạn sẽ được hoàn tiền";
    case "refunded":
      return "Đơn hàng đã được hoàn tiền.";
  }
}
