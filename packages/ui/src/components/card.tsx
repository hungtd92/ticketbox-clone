import type { ComponentProps } from "react";
import { mergeClasses } from "./classes";

export function Card({ className, ...props }: ComponentProps<"div">) {
  return (
    <div
      className={mergeClasses("rounded-card border border-border bg-surface", className)}
      {...props}
    />
  );
}
