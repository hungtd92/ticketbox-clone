import type { ReactNode } from "react";
import { Card } from "./card";

export function Stat({ label, value, note }: { label: string; value: string; note?: ReactNode }) {
  return <Card className="min-w-0 rounded-xl p-gutter-lg md:p-5">
    <p className="text-label-sm font-semibold text-muted">{label}</p>
    <p className="break-words text-headline-sm font-semibold tabular-nums">{value}</p>
    {note && <p className="mt-1 text-body-sm text-muted">{note}</p>}
  </Card>;
}
