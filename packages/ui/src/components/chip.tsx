import type { ComponentProps, ReactNode } from "react";
import { mergeClasses } from "./classes";

type ChipProps = Omit<ComponentProps<"button">, "aria-pressed"> & (
  | { variant?: "filter"; selected?: boolean; icon?: never }
  | { variant: "input" | "with-icon"; selected?: never; icon: ReactNode }
);

export function Chip({ variant = "filter", selected = false, icon, className, type, children, ...props }: ChipProps) {
  return (
    <button
      {...props}
      type={type ?? "button"}
      aria-pressed={variant === "filter" ? selected : undefined}
      className={mergeClasses(
        "inline-flex min-h-target min-w-target items-center justify-center gap-2 rounded-full border px-4 text-label-md focus-visible:outline-primary disabled:cursor-not-allowed disabled:border-border disabled:bg-surface-container-low disabled:text-muted",
        selected ? "border-ink bg-ink text-surface" : "border-border bg-surface text-ink",
        className,
      )}
    >
      {icon && <span aria-hidden="true" className="inline-flex">{icon}</span>}
      {children}
    </button>
  );
}
