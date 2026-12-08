import Link from "next/link";

const links = [
  { href: "/terms", label: "Điều khoản" },
  { href: "/refund-policy", label: "Chính sách hoàn vé" },
  { href: "/contact", label: "Liên hệ" },
];

export function SiteFooter() {
  return (
    <footer className="border-t border-border bg-surface">
      <div className="mx-auto flex max-w-page flex-wrap items-center justify-between gap-x-3 px-6 py-2.5 text-body-sm text-muted">
        <p>VéHub — dự án học tập, không bán vé thật</p>
        <nav aria-label="Chính sách và liên hệ">
          <ul className="flex flex-wrap items-center gap-x-1">
            {links.map(({ href, label }, index) => (
              <li key={href} className="flex items-center gap-1">
                {index > 0 && <span aria-hidden="true">·</span>}
                <Link href={href} className="inline-flex min-h-target items-center hover:text-primary-ink hover:underline focus-visible:outline-primary">
                  {label}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
      </div>
    </footer>
  );
}
