const policies = ["Điều khoản", "Chính sách hoàn vé", "Liên hệ"];

export function SiteFooter() {
  return (
    <footer className="border-t border-border bg-surface-container-low">
      <div className="mx-auto flex max-w-page flex-wrap items-center justify-between gap-gutter-md px-gutter-lg py-gutter-xl text-body-sm text-muted lg:px-section">
        <p>VéHub — dự án học tập, không bán vé thật</p>
        <ul className="flex flex-wrap gap-x-gutter-xl gap-y-gutter-xs">
          {policies.map((label) => <li key={label}>{label}</li>)}
        </ul>
      </div>
    </footer>
  );
}
