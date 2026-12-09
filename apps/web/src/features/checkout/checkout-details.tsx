import { Card } from "@ticketbox/ui/card";
import { shortId } from "../../lib/short-id";

export function PaymentMethods() {
  return <Card className="rounded-xl p-gutter-xl lg:p-8">
    <fieldset className="space-y-gutter-md">
      <legend className="mb-gutter-lg text-headline-sm font-semibold">Phương thức thanh toán</legend>
      <label className="flex items-center gap-gutter-md rounded-lg border-2 border-primary bg-primary-soft p-gutter-lg text-body-md">
        <input type="radio" name="payment" defaultChecked aria-labelledby="payment-mock-label" aria-describedby="payment-mock" className="accent-primary" />
        <span><strong id="payment-mock-label" className="block">Cổng thanh toán thử nghiệm</strong>
          <span id="payment-mock" className="text-body-sm text-muted">Mock gateway, dùng cho MVP và load test</span></span>
      </label>
      <label className="flex items-center gap-gutter-md rounded-lg border border-border bg-surface-container-low p-gutter-lg text-body-md text-muted">
        <input type="radio" name="payment" disabled />
        <span><strong className="block">VNPay (sandbox)</strong><span className="text-body-sm">Có ở V2</span></span>
      </label>
    </fieldset>
  </Card>;
}

export function HoldReference({ holdId }: { holdId: string }) {
  return <p className="text-body-sm text-muted">
    Mã giữ chỗ: <span title={holdId} className="font-mono text-mono-sm tabular-nums">{shortId("HLD", holdId)}</span>. Bấm Thanh toán nhiều lần cũng chỉ tạo một đơn.
  </p>;
}
