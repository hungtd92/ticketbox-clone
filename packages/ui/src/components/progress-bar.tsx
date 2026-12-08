export function ProgressBar({ label, value }: { label: string; value: number }) {
  return <div role="progressbar" aria-label={label} aria-valuenow={value}
    aria-valuemin={0} aria-valuemax={100} className="h-2 min-w-24 overflow-hidden rounded-full bg-border">
    <div className="h-full bg-primary" style={{ width: `${value}%` }} />
  </div>;
}
