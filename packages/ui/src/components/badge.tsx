import type { ComponentProps } from "react";
import { mergeClasses } from "./classes";

const variants = {
  success: "bg-success-container text-success-ink",
  warning: "bg-warning-container text-warning-ink",
  error: "bg-error-container text-error-ink",
  status: "bg-primary-soft text-primary",
  numeric: "bg-surface-container-low text-ink tabular-nums",
};

type BadgeProps = ComponentProps<"span"> & { variant?: keyof typeof variants };

export function Badge({ variant = "status", className, ...props }: BadgeProps) {
  return (
    <span
      className={mergeClasses(
        "inline-flex rounded-full px-3 py-1 font-sans text-label-sm font-semibold",
        variants[variant],
        className,
      )}
      {...props}
    />
  );
}
