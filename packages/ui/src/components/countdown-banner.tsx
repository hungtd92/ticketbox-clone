import { Icon } from "./icon";

export function CountdownBanner({ seconds }: { seconds: number }) {
  const remaining = Math.max(0, Math.floor(seconds));
  const minutes = String(Math.floor(remaining / 60)).padStart(2, "0");
  const remainder = String(remaining % 60).padStart(2, "0");

  return (
    <div className={remaining < 60 ? "bg-error-container text-error-ink" : "bg-warning-container text-warning-ink"}>
      <div className="mx-auto flex max-w-page items-center justify-between gap-gutter-md px-gutter-lg py-gutter-md lg:px-section">
        <p className="flex items-center gap-gutter-sm text-body-md font-semibold"><Icon name="timer" className="!text-xl" /><span>{remaining === 0 ? "Thời gian giữ vé đã hết." : "Vé của bạn đang được giữ. Hoàn tất thanh toán trước khi hết giờ."}</span></p>
        <p role="timer" className="shrink-0 font-mono text-title-lg font-semibold tabular-nums">{minutes}:{remainder}</p>
      </div>
    </div>
  );
}
