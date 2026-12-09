"use client";

import { Badge } from "@ticketbox/ui/badge";
import { Icon } from "@ticketbox/ui/icon";
import Link from "next/link";
import { usePathname } from "next/navigation";
import type { ReactNode } from "react";
import { Logo } from "./header";

type MenuItem = { label: string; href?: string; icon?: string; count?: number };

export function AppShell({ variant, menu, children }: {
  variant: "org" | "admin";
  menu: MenuItem[];
  children: ReactNode;
}) {
  const path = usePathname();
  const org = variant === "org";

  return (
    <div className="min-h-screen bg-surface-container-low md:grid md:grid-cols-[16rem_minmax(0,1fr)]">
      <aside className={`min-w-0 px-gutter-lg py-gutter-md md:p-5 ${org ? "bg-dark-background text-surface" : "border-b border-border bg-surface md:border-b-0 md:border-r"}`}>
        <div className="flex items-center gap-gutter-sm md:px-gutter-sm">
          <Logo singleColor />
          <Badge variant="numeric" className={`px-2 py-0 ${org ? "bg-surface/10 text-surface" : ""}`}>{org ? "BTC" : "Admin"}</Badge>
        </div>
        <nav aria-label={org ? "Ban tổ chức" : "Quản trị"} className="mt-gutter-md flex gap-gutter-xs overflow-x-auto p-1 md:grid">
          {menu.map(({ href, label, icon, count }) => {
            const destination = href?.startsWith("/org/showtimes#") && path.endsWith("/stats")
              ? path + href.slice(href.indexOf("#")) : href;
            const active = !!href && (path === href || (org && path.startsWith(href + "/")));
            const style = "flex min-h-target shrink-0 items-center gap-gutter-sm whitespace-nowrap rounded-md px-gutter-md text-body-sm font-medium focus-visible:outline focus-visible:outline-2 focus-visible:-outline-offset-2";
            const content = <>{icon && <Icon name={icon} className="!text-headline-sm" />}<span>{label}</span>
              {count !== undefined && <Badge variant="numeric" className={`ml-auto min-w-6 justify-center px-1 py-1 ${active ? "bg-primary text-surface" : ""}`}>{count}</Badge>}
            </>;
            return destination
              ? <Link key={label} href={destination} aria-current={active ? "page" : undefined}
                  className={`${style} ${active ? (org ? "bg-primary text-surface" : "bg-primary-soft text-primary") : (org ? "text-border-strong hover:bg-surface/10" : "hover:bg-surface-container-low")}`}>{content}</Link>
              : <span key={label} role="link" aria-disabled="true" className={`${style} ${org ? "text-border-strong" : "text-muted"}`}>{content}</span>;
          })}
        </nav>
      </aside>
      <main className="min-w-0 px-gutter-lg py-gutter-xl md:p-8">{children}</main>
    </div>
  );
}
