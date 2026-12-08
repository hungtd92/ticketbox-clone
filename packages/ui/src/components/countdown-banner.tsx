export function CountdownBanner({ seconds }: { seconds: number }) {
  const minutes = String(Math.floor(seconds / 60)).padStart(2, "0");
  const remainder = String(seconds % 60).padStart(2, "0");
  return <div className={seconds < 60 ? "bg-danger-soft text-danger" : "bg-warning-soft text-warning-ink"}>
    <div className="mx-auto flex max-w-page flex-wrap items-center justify-between gap-2 px-6 py-3">
      <p>{seconds === 0 ? "Thời gian giữ vé đã hết." : "Vé của bạn đang được giữ. Hoàn tất thanh toán trước khi hết giờ."}</p>
      <p role="timer" className="text-2xl font-bold tabular-nums">{minutes}:{remainder}</p>
    </div>
  </div>;
}
