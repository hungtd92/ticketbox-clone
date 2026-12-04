import type { ComponentProps } from "react";
import { mergeClasses } from "./classes";

const variants = {
  success: "bg-success-soft text-success-ink",
  warning: "bg-warning-soft text-warning-ink",
  danger: "bg-danger-soft text-danger",
  info: "bg-primary-soft text-primary-ink",
};

type BadgeProps = ComponentProps<"span"> & { variant?: keyof typeof variants };

export function Badge({ variant = "info", className, ...props }: BadgeProps) {
  return (
    <span
      className={mergeClasses(
        "inline-flex rounded-full px-3 py-1 font-sans text-caption font-semibold",
        variants[variant],
        className,
      )}
      {...props}
    />
  );
}
