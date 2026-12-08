import type { ReactNode } from "react";
import { Card } from "./card";

export function Stat({ label, value, note }: { label: string; value: string; note?: ReactNode }) {
  return <Card className="min-w-0 bg-surface-container-low p-4">
    <p className="text-label-sm text-muted">{label}</p>
    <p className="break-words text-headline-md font-bold tabular-nums">{value}</p>
    {note && <p className="mt-1 text-body-sm text-muted">{note}</p>}
  </Card>;
}
