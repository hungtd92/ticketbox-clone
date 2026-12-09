"use client";

import { useId } from "react";
import type { ReactNode } from "react";

type TabsProps<Value extends string> = {
  label: string;
  options: readonly { value: Value; label: string }[];
  value: Value;
  onChange: (value: Value) => void;
  children: ReactNode;
  variant?: "default" | "pill";
};

export function Tabs<Value extends string>({ label, options, value, onChange, children, variant = "default" }: TabsProps<Value>) {
  const id = useId();
  const tabId = (option: Value) => `${id}-${option}`;
  return (
    <div className="contents">
      <div role="tablist" aria-label={label} className={`inline-flex w-fit gap-gutter-xs p-gutter-xs ${variant === "pill" ? "rounded-full border border-border bg-surface-container-low" : "rounded-md bg-border"}`}>
        {options.map((option, index) => (
          <button
            key={option.value}
            id={tabId(option.value)}
            type="button"
            role="tab"
            tabIndex={value === option.value ? 0 : -1}
            aria-selected={value === option.value}
            aria-controls={`${id}-panel`}
            onClick={() => onChange(option.value)}
            onKeyDown={(event) => {
              const offsets: Record<string, number> = { ArrowRight: 1, ArrowLeft: -1, Home: -index, End: options.length - 1 - index };
              if (!Object.hasOwn(offsets, event.key)) return;
              event.preventDefault();
              const next = options[(index + offsets[event.key] + options.length) % options.length].value;
              onChange(next);
              document.getElementById(tabId(next))?.focus();
            }}
            className={`min-h-target min-w-target px-gutter-lg text-body-md focus-visible:outline-primary ${variant === "pill" ? "rounded-full" : "rounded-md"} ${value === option.value ? "bg-surface font-semibold text-ink" : "text-muted"}`}
          >{option.label}</button>
        ))}
      </div>
      <div id={`${id}-panel`} role="tabpanel" tabIndex={0} aria-labelledby={tabId(value)} className="w-full">
        {children}
      </div>
    </div>
  );
}
