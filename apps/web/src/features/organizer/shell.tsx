"use client";

import { Button } from "@ticketbox/ui/button";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { createContext, useContext, type ReactNode } from "react";
import { useSession } from "../../lib/auth";
import { organizerApi } from "./api";

const menu = [
  { label: "Sự kiện của tôi", href: "/org/events" },
  { label: "Dashboard suất diễn", href: "/org/showtimes" },
  { label: "Hạng vé", href: "/org/showtimes#ticket-tiers" },
  { label: "Người mua", href: "/org/showtimes#recent-buyers" },
  { label: "Staff check-in · V2" },
  { label: "Hồ sơ BTC", href: "/org/profile" },
];

const OrganizerSession = createContext({ id: "", token: "" });

export function useOrganizer() {
  const { id, token } = useContext(OrganizerSession);
  return { api: organizerApi(token), key: ["organizer", id] };
}

export function OrganizerShell({ children }: { children: ReactNode }) {
  const path = usePathname();
  const session = useSession();
  return (
    <div className="min-h-screen bg-bg md:grid md:grid-cols-[14rem_1fr]">
      <aside className="bg-admin-nav p-4 text-surface">
        <Link href="/" className="inline-flex min-h-target items-center gap-2 px-2 text-headline-md font-bold">
          VéHub <span className="text-label-sm font-medium text-border-strong">BTC</span>
        </Link>
        <nav aria-label="Ban tổ chức" className="mt-3 flex flex-wrap gap-1 md:grid">
          {menu.map(({ href, label }) => {
            const destination = href?.startsWith("/org/showtimes#") && path.endsWith("/stats")
              ? path + href.slice(href.indexOf("#")) : href;
            const active = href && !href.includes("#") && path.startsWith(href);
            const style = "flex min-h-target items-center rounded-md px-3 text-body-md";
            return destination
              ? <Link key={label} href={destination} aria-current={active ? "location" : undefined}
                  className={`${style} ${active ? "bg-primary-ink font-semibold" : "hover:bg-ink"}`}>{label}</Link>
              : <span key={label} aria-disabled="true" className={`${style} text-border-strong`}>{label}</span>;
          })}
        </nav>
      </aside>
      <main className="min-w-0 p-4 md:p-7">
        {session.isPending ? <p role="status">Đang tải phiên đăng nhập…</p>
          : session.isError ? <p role="alert">Không thể tải phiên đăng nhập. <Button onClick={() => session.refetch()}>Thử lại</Button></p>
          : session.data ? (
            <OrganizerSession.Provider value={{ id: session.data.user.id, token: session.data.accessToken }}>
              {children}
            </OrganizerSession.Provider>
          ) : <Button asChild><Link href="/login">Đăng nhập để quản lý sự kiện</Link></Button>}
      </main>
    </div>
  );
}
