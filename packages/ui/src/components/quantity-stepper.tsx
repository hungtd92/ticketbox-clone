import { Button } from "./button";

export function QuantityStepper({ name, value, max, disabled, onChange }: {
  name: string;
  value: number;
  max: number;
  disabled?: boolean;
  onChange: (value: number) => void;
}) {
  return <div className="flex items-center gap-2">
    <Button variant="secondary" className="size-target rounded-full p-0" disabled={disabled || value === 0}
      aria-label={`Giảm số lượng ${name}`} onClick={() => onChange(value - 1)}>−</Button>
    <output className="tabular-nums" aria-label={`Số lượng ${name}`}>{value}</output>
    <Button variant="secondary" className="size-target rounded-full p-0" disabled={disabled || value >= max}
      aria-label={`Tăng số lượng ${name}`} onClick={() => onChange(value + 1)}>+</Button>
  </div>;
}
