export function CountdownBanner({ seconds }: { seconds: number }) {
  const remaining = Math.max(0, Math.floor(seconds));
  const minutes = String(Math.floor(remaining / 60)).padStart(2, "0");
  const remainder = String(remaining % 60).padStart(2, "0");

  return (
    <div className={remaining < 60 ? "bg-error-container text-error-ink" : "bg-warning-container text-warning-ink"}>
      <div className="mx-auto flex max-w-page flex-wrap items-center justify-between gap-2 px-6 py-3">
        <p>{remaining === 0 ? "Thời gian giữ vé đã hết." : "Vé của bạn đang được giữ. Hoàn tất thanh toán trước khi hết giờ."}</p>
        <p role="timer" className="font-mono text-headline-md font-semibold tabular-nums">{minutes}:{remainder}</p>
      </div>
    </div>
  );
}
