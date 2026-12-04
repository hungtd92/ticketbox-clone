import { Slot } from "@radix-ui/react-slot";
import { clsx } from "clsx";
import type { ComponentProps } from "react";
import { mergeClasses } from "./classes";

const variants = {
  primary: "bg-primary text-surface hover:bg-primary-ink",
  secondary: "border border-border-strong bg-surface text-ink hover:bg-bg",
  "danger-outline": "border border-danger bg-surface text-danger hover:bg-danger-soft",
  success: "bg-success text-surface hover:bg-success-ink",
};

type ButtonProps = ComponentProps<"button"> & {
  asChild?: boolean;
  variant?: keyof typeof variants;
};

export function Button({
  asChild = false,
  type,
  variant = "primary",
  className,
  ...props
}: ButtonProps) {
  const Component = asChild ? Slot : "button";

  return (
    <Component
      type={asChild ? undefined : type ?? "button"}
      className={mergeClasses(
        clsx(
          "inline-flex min-h-target min-w-target items-center justify-center rounded-button px-4 font-sans text-ui font-semibold focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary disabled:cursor-not-allowed disabled:border-border disabled:bg-disabled-surface disabled:text-disabled",
          variants[variant],
          className,
        ),
      )}
      {...props}
    />
  );
}
