"use client";

import { useId, type ComponentProps, type ReactNode } from "react";
import { mergeClasses } from "./classes";

type FieldProps = {
  label: string;
  error?: string;
  leadingIcon?: ReactNode;
  hideLabel?: boolean;
} & (
  | ({ as?: "input" } & ComponentProps<"input">)
  | ({ as: "select" } & ComponentProps<"select">)
  | ({ as: "textarea" } & ComponentProps<"textarea">)
);

export function Field({
  id,
  label,
  error,
  leadingIcon,
  hideLabel,
  className,
  "aria-describedby": describedBy,
  "aria-invalid": invalid,
  ...control
}: FieldProps) {
  const generatedId = useId();
  const controlId = id ?? generatedId;
  const errorId = `${controlId}-error`;
  const attributes = {
    id: controlId,
    "aria-describedby": error ? [describedBy, errorId].filter(Boolean).join(" ") : describedBy,
    "aria-invalid": error ? true : invalid,
    className: mergeClasses(
      "min-h-target min-w-0 w-full rounded-control border border-border-strong bg-surface px-inset text-body text-ink placeholder:text-muted focus-visible:outline focus-visible:outline-2 focus-visible:outline-primary",
      leadingIcon && "pl-11",
      error && "border-danger",
      className,
    ),
  };

  const { as, ...props } = control;

  return (
    <div className="flex min-w-0 flex-col gap-1">
      <label htmlFor={controlId} className={hideLabel ? "sr-only" : "text-label font-medium text-muted"}>
        {label}
      </label>
      <div className="relative flex">
        {leadingIcon && (
          <span aria-hidden="true" className="pointer-events-none absolute inset-y-0 left-inset flex items-center text-muted">
            {leadingIcon}
          </span>
        )}
        {as === "select" ? (
          <select {...(props as ComponentProps<"select">)} {...attributes} />
        ) : as === "textarea" ? (
          <textarea {...(props as ComponentProps<"textarea">)} {...attributes} />
        ) : (
          <input {...(props as ComponentProps<"input">)} {...attributes} />
        )}
      </div>
      {error && <p id={errorId} className="text-caption text-danger">{error}</p>}
    </div>
  );
}
