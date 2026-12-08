export function ProgressBar({ label, value }: { label: string; value: number }) {
  const progress = Math.min(100, Math.max(0, value));
  return <div role="progressbar" aria-label={label} aria-valuenow={progress}
    aria-valuemin={0} aria-valuemax={100} className="h-2 min-w-24 overflow-hidden rounded-full bg-border">
    <div className="h-full bg-primary motion-safe:transition-[width] motion-safe:duration-150 motion-safe:ease-out" style={{ width: `${progress}%` }} />
  </div>;
}
