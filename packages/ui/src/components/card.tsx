import type { ComponentProps } from "react";
import { mergeClasses } from "./classes";

const variants = {
  default: "rounded-lg",
  interactive: "group aspect-[4/3] overflow-hidden rounded-lg motion-safe:transition-shadow motion-safe:duration-150 motion-safe:ease-out hover:shadow-subtle",
  elevated: "rounded-xl shadow-floating",
};

type CardProps = ComponentProps<"div"> & { variant?: keyof typeof variants };

export function Card({ variant = "default", className, ...props }: CardProps) {
  return (
    <div
      className={mergeClasses("border border-border bg-surface", variants[variant], className)}
      {...props}
    />
  );
}
