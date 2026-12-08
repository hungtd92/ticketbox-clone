import { mergeClasses } from "./classes";

export function Icon({ name, label, className }: { name: string; label?: string; className?: string }) {
  return (
    <span
      className={mergeClasses("material-symbols-outlined", className)}
      role={label ? "img" : undefined}
      aria-label={label}
      aria-hidden={label ? undefined : true}
    >
      {name}
    </span>
  );
}
