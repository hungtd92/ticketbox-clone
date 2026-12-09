import { mergeClasses } from "./classes";

export function ImagePlaceholder({ className }: { className?: string } = {}) {
  return (
    <div className={mergeClasses("grid aspect-video place-items-center rounded-md bg-surface-container-low text-body-md text-muted", className)}>
      Chưa có ảnh bìa
    </div>
  );
}
